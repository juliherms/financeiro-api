package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.RecorrenciaRequest;
import br.com.financas.dto.response.RecorrenciaResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.RecorrenciaMapper;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecorrenciaService {

    private final RecorrenciaRepository recorrenciaRepository;
    private final LancamentoRepository lancamentoRepository;
    private final CategoriaService categoriaService;
    private final MaterializacaoRecorrenciaService materializacao;
    private final RecorrenciaMapper mapper;
    private final Clock clock;

    public RecorrenciaService(RecorrenciaRepository recorrenciaRepository, LancamentoRepository lancamentoRepository,
                              CategoriaService categoriaService, MaterializacaoRecorrenciaService materializacao,
                              RecorrenciaMapper mapper, Clock clock) {
        this.recorrenciaRepository = recorrenciaRepository;
        this.lancamentoRepository = lancamentoRepository;
        this.categoriaService = categoriaService;
        this.materializacao = materializacao;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RecorrenciaResponse> listar(Long usuarioId, Boolean ativa) {
        List<Recorrencia> lista = ativa == null
                ? recorrenciaRepository.findByUsuarioIdOrderByDescricaoAscIdAsc(usuarioId)
                : recorrenciaRepository.findByUsuarioIdAndAtivaOrderByDescricaoAscIdAsc(usuarioId, ativa);
        return lista.stream().map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public RecorrenciaResponse obter(Long usuarioId, Long id) {
        return mapper.toResponse(buscar(usuarioId, id));
    }

    /** RF17: cria a regra e materializa o mês corrente e o seguinte (se dentro do período). */
    @Transactional
    public RecorrenciaResponse criar(Long usuarioId, RecorrenciaRequest request) {
        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        exigirCategoriaAtiva(categoria);
        validarPeriodo(request.competenciaInicio(), request.competenciaFim());

        Recorrencia r = new Recorrencia();
        r.setUsuario(categoria.getUsuario());
        r.setCategoria(categoria);
        r.setNatureza(request.natureza() != null ? request.natureza() : categoria.getNaturezaPadrao());
        aplicarCampos(r, request);
        r.setAtiva(request.ativa() == null || request.ativa());
        r = recorrenciaRepository.save(r);

        materializacao.gerarCorrenteESeguinte(r);
        return mapper.toResponse(r);
    }

    /**
     * RF21/RF22: altera a regra. Apenas lançamentos PREVISTOS com competência ≥ mês atual e não
     * editados manualmente acompanham a mudança; REALIZADOS nunca mudam. Desativar (ativa=false)
     * cancela os PREVISTOS futuros; reativar restaura os CANCELADOS futuros não editados.
     */
    @Transactional
    public RecorrenciaResponse atualizar(Long usuarioId, Long id, RecorrenciaRequest request) {
        Recorrencia r = buscar(usuarioId, id);
        validarPeriodo(request.competenciaInicio(), request.competenciaFim());

        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        if (!categoria.getId().equals(r.getCategoria().getId())) {
            exigirCategoriaAtiva(categoria);
            r.setCategoria(categoria);
        }
        if (request.natureza() != null) {
            r.setNatureza(request.natureza());
        }
        aplicarCampos(r, request);

        boolean estavaAtiva = r.isAtiva();
        boolean ficaAtiva = request.ativa() == null ? estavaAtiva : request.ativa();
        r.setAtiva(ficaAtiva);
        r = recorrenciaRepository.save(r);

        YearMonth atual = YearMonth.now(clock);
        if (estavaAtiva && !ficaAtiva) {
            cancelarPrevistosFuturos(usuarioId, r, atual);
        } else if (ficaAtiva) {
            if (!estavaAtiva) {
                restaurarCanceladosFuturos(usuarioId, r, atual);
            }
            sincronizarPrevistosFuturos(usuarioId, r, atual);
            materializacao.gerarCorrenteESeguinte(r);
        }
        return mapper.toResponse(r);
    }

    /** Encerra a recorrência (exclusão lógica) e cancela os lançamentos PREVISTOS futuros (RF22). */
    @Transactional
    public void encerrar(Long usuarioId, Long id) {
        Recorrencia r = buscar(usuarioId, id);
        if (r.isAtiva()) {
            r.setAtiva(false);
            recorrenciaRepository.save(r);
        }
        cancelarPrevistosFuturos(usuarioId, r, YearMonth.now(clock));
    }

    private void cancelarPrevistosFuturos(Long usuarioId, Recorrencia r, YearMonth atual) {
        LocalDateTime agora = LocalDateTime.now(clock);
        for (Lancamento l : previstosFuturos(usuarioId, r, atual, StatusLancamento.PREVISTO)) {
            l.setStatus(StatusLancamento.CANCELADO);
            l.setAtualizadoEm(agora);
        }
    }

    private void restaurarCanceladosFuturos(Long usuarioId, Recorrencia r, YearMonth atual) {
        LocalDateTime agora = LocalDateTime.now(clock);
        for (Lancamento l : previstosFuturos(usuarioId, r, atual, StatusLancamento.CANCELADO)) {
            if (!l.isEditadoManualmente()) {
                l.setStatus(StatusLancamento.PREVISTO);
                l.setAtualizadoEm(agora);
            }
        }
    }

    /** Propaga a regra aos PREVISTOS futuros não editados; os que saem do período são cancelados. */
    private void sincronizarPrevistosFuturos(Long usuarioId, Recorrencia r, YearMonth atual) {
        LocalDateTime agora = LocalDateTime.now(clock);
        for (Lancamento l : previstosFuturos(usuarioId, r, atual, StatusLancamento.PREVISTO)) {
            if (l.isEditadoManualmente()) {
                continue;
            }
            if (!r.contemCompetencia(l.getCompetencia())) {
                l.setStatus(StatusLancamento.CANCELADO);
            } else {
                l.setCategoria(r.getCategoria());
                l.setTipo(r.getCategoria().getTipo());
                l.setNatureza(r.getNatureza());
                l.setDescricao(r.getDescricao());
                l.setValor(r.getValor());
                l.definirData(r.dataEm(l.getCompetencia()));
            }
            l.setAtualizadoEm(agora);
        }
    }

    private List<Lancamento> previstosFuturos(Long usuarioId, Recorrencia r, YearMonth atual, StatusLancamento status) {
        return lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                usuarioId, r.getId(), status, atual);
    }

    private static void aplicarCampos(Recorrencia r, RecorrenciaRequest request) {
        r.setDescricao(request.descricao().trim());
        r.setValor(Dinheiro.normalizar(request.valor()));
        r.setDiaVencimento(request.diaVencimento());
        r.setCompetenciaInicio(request.competenciaInicio());
        r.setCompetenciaFim(request.competenciaFim());
    }

    private Recorrencia buscar(Long usuarioId, Long id) {
        return recorrenciaRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Recorrência não encontrada."));
    }

    private static void validarPeriodo(YearMonth inicio, YearMonth fim) {
        if (fim != null && fim.isBefore(inicio)) {
            throw new RegraNegocioException("PERIODO_INVALIDO",
                    "A competência de fim não pode ser anterior à competência de início.");
        }
    }

    /** RN05. */
    private static void exigirCategoriaAtiva(Categoria categoria) {
        if (!categoria.isAtiva()) {
            throw new RegraNegocioException("CATEGORIA_INATIVA",
                    "A categoria '" + categoria.getNome() + "' está inativa e não pode receber recorrências.");
        }
    }
}
