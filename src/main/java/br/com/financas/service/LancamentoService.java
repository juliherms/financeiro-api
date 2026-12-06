package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.EfetivarRequest;
import br.com.financas.dto.request.LancamentoFiltro;
import br.com.financas.dto.request.LancamentoRequest;
import br.com.financas.dto.response.LancamentoResponse;
import br.com.financas.dto.response.PaginaResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.LancamentoMapper;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.LancamentoSpecs;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LancamentoService {

    private final LancamentoRepository lancamentoRepository;
    private final CategoriaService categoriaService;
    private final MaterializacaoRecorrenciaService materializacao;
    private final LancamentoMapper mapper;
    private final Clock clock;

    public LancamentoService(LancamentoRepository lancamentoRepository, CategoriaService categoriaService,
                             MaterializacaoRecorrenciaService materializacao, LancamentoMapper mapper, Clock clock) {
        this.lancamentoRepository = lancamentoRepository;
        this.categoriaService = categoriaService;
        this.materializacao = materializacao;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * RF14: paginada, filtros opcionais, ordenação padrão por data desc. Antes de consultar, garante
     * a materialização das recorrências da competência (RF19, quando ≤ mês atual + 1).
     */
    @Transactional(readOnly = true)
    public PaginaResponse<LancamentoResponse> listar(Long usuarioId, LancamentoFiltro filtro, int pagina, int tamanho) {
        materializacao.garantir(usuarioId, filtro.competencia());
        PageRequest pageable = PageRequest.of(pagina, tamanho,
                Sort.by(Sort.Order.desc("data"), Sort.Order.desc("id")));
        Page<Lancamento> page = lancamentoRepository.findAll(LancamentoSpecs.doUsuario(usuarioId, filtro), pageable);
        return PaginaResponse.de(page, mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public LancamentoResponse obter(Long usuarioId, Long id) {
        return mapper.toResponse(buscar(usuarioId, id));
    }

    /** RF09–RF13. */
    @Transactional
    public LancamentoResponse criar(Long usuarioId, LancamentoRequest request) {
        rejeitarStatusCancelado(request.status());
        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        exigirCategoriaAtiva(categoria);

        LocalDateTime agora = LocalDateTime.now(clock);
        Lancamento l = new Lancamento();
        l.setUsuario(categoria.getUsuario());
        l.setCategoria(categoria);
        l.setTipo(categoria.getTipo());
        l.setNatureza(request.natureza() != null ? request.natureza() : categoria.getNaturezaPadrao());
        l.setDescricao(request.descricao().trim());
        l.setValor(Dinheiro.normalizar(request.valor()));
        l.definirData(request.data());
        l.setStatus(request.status() != null ? request.status() : statusPadrao(request.data()));
        l.setObservacao(request.observacao());
        l.setEditadoManualmente(false);
        l.setCriadoEm(agora);
        l.setAtualizadoEm(agora);
        return mapper.toResponse(lancamentoRepository.save(l));
    }

    /**
     * Atualização completa dos dados do lançamento. Natureza e status omitidos mantêm o valor atual.
     * Lançamentos gerados (recorrência/parcelamento) ficam marcados como editados manualmente (RF16).
     */
    @Transactional
    public LancamentoResponse atualizar(Long usuarioId, Long id, LancamentoRequest request) {
        Lancamento l = buscar(usuarioId, id);
        exigirNaoCancelado(l);
        rejeitarStatusCancelado(request.status());

        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        if (!categoria.getId().equals(l.getCategoria().getId())) {
            exigirCategoriaAtiva(categoria);
            l.setCategoria(categoria);
            l.setTipo(categoria.getTipo());
        }
        if (request.natureza() != null) {
            l.setNatureza(request.natureza());
        }
        if (request.status() != null) {
            l.setStatus(request.status());
        }
        l.setDescricao(request.descricao().trim());
        l.setValor(Dinheiro.normalizar(request.valor()));
        l.definirData(request.data());
        l.setObservacao(request.observacao());
        if (l.isGerado()) {
            l.setEditadoManualmente(true);
        }
        l.setAtualizadoEm(LocalDateTime.now(clock));
        return mapper.toResponse(lancamentoRepository.save(l));
    }

    /** RF15: PREVISTO → REALIZADO, ajustando opcionalmente valor e data efetivos. */
    @Transactional
    public LancamentoResponse efetivar(Long usuarioId, Long id, EfetivarRequest ajustes) {
        Lancamento l = buscar(usuarioId, id);
        if (l.getStatus() != StatusLancamento.PREVISTO) {
            throw new RegraNegocioException("STATUS_INVALIDO",
                    "Somente lançamentos PREVISTOS podem ser efetivados.");
        }
        boolean ajustou = false;
        if (ajustes != null) {
            if (ajustes.valor() != null && ajustes.valor().compareTo(l.getValor()) != 0) {
                l.setValor(Dinheiro.normalizar(ajustes.valor()));
                ajustou = true;
            }
            if (ajustes.data() != null && !ajustes.data().equals(l.getData())) {
                l.definirData(ajustes.data());
                ajustou = true;
            }
        }
        l.setStatus(StatusLancamento.REALIZADO);
        if (ajustou && l.isGerado()) {
            l.setEditadoManualmente(true);
        }
        l.setAtualizadoEm(LocalDateTime.now(clock));
        return mapper.toResponse(lancamentoRepository.save(l));
    }

    /** Cancela o lançamento (idempotente). Lançamentos cancelados são ignorados nos cálculos (RN03). */
    @Transactional
    public void cancelar(Long usuarioId, Long id) {
        Lancamento l = buscar(usuarioId, id);
        if (l.getStatus() != StatusLancamento.CANCELADO) {
            l.setStatus(StatusLancamento.CANCELADO);
            l.setAtualizadoEm(LocalDateTime.now(clock));
        }
    }

    /** Somente lançamentos avulsos podem ser excluídos; gerados devem ser cancelados. */
    @Transactional
    public void excluir(Long usuarioId, Long id) {
        Lancamento l = buscar(usuarioId, id);
        if (l.isGerado()) {
            throw new RegraNegocioException("LANCAMENTO_GERADO",
                    "Lançamentos gerados por recorrência ou parcelamento não podem ser excluídos; cancele-os.");
        }
        lancamentoRepository.delete(l);
    }

    private Lancamento buscar(Long usuarioId, Long id) {
        return lancamentoRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Lançamento não encontrado."));
    }

    /** RF12: data ≤ hoje → REALIZADO; data > hoje → PREVISTO. */
    private StatusLancamento statusPadrao(LocalDate data) {
        return data.isAfter(LocalDate.now(clock)) ? StatusLancamento.PREVISTO : StatusLancamento.REALIZADO;
    }

    /** RN05. */
    private static void exigirCategoriaAtiva(Categoria categoria) {
        if (!categoria.isAtiva()) {
            throw new RegraNegocioException("CATEGORIA_INATIVA",
                    "A categoria '" + categoria.getNome() + "' está inativa e não pode receber lançamentos.");
        }
    }

    private static void exigirNaoCancelado(Lancamento l) {
        if (l.getStatus() == StatusLancamento.CANCELADO) {
            throw new RegraNegocioException("LANCAMENTO_CANCELADO",
                    "Lançamentos cancelados não podem ser editados.");
        }
    }

    private static void rejeitarStatusCancelado(StatusLancamento status) {
        if (status == StatusLancamento.CANCELADO) {
            throw new RegraNegocioException("STATUS_INVALIDO",
                    "Para cancelar um lançamento use a ação de cancelar.");
        }
    }
}
