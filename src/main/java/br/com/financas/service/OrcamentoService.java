package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.OrcamentoRequest;
import br.com.financas.dto.response.OrcamentoResponse;
import br.com.financas.dto.response.SituacaoOrcamentoResponse;
import br.com.financas.exception.ConflitoException;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.OrcamentoMapper;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.entity.Orcamento;
import br.com.financas.model.enums.SituacaoOrcamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.OrcamentoRepository;
import br.com.financas.repository.TotalPorCategoria;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orçamento por categoria de despesa (RF33–RF35). O orçamento vigente de uma categoria em um mês é o de
 * maior {@code competenciaInicio ≤ mês} (RF34); a situação compara o gasto (REALIZADO + PREVISTO) com o
 * limite usando {@code percentualAlertaOrcamento} da configuração do usuário (RF35).
 */
@Service
public class OrcamentoService {

    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private final OrcamentoRepository orcamentoRepository;
    private final CategoriaService categoriaService;
    private final LancamentoRepository lancamentoRepository;
    private final ConfiguracaoFinanceiraRepository configuracaoRepository;
    private final OrcamentoMapper mapper;

    public OrcamentoService(OrcamentoRepository orcamentoRepository, CategoriaService categoriaService,
                            LancamentoRepository lancamentoRepository,
                            ConfiguracaoFinanceiraRepository configuracaoRepository, OrcamentoMapper mapper) {
        this.orcamentoRepository = orcamentoRepository;
        this.categoriaService = categoriaService;
        this.lancamentoRepository = lancamentoRepository;
        this.configuracaoRepository = configuracaoRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<OrcamentoResponse> listar(Long usuarioId, Long categoriaId) {
        List<Orcamento> orcamentos = categoriaId == null
                ? orcamentoRepository.findByUsuarioIdOrderByCategoriaNomeAscCompetenciaInicioDesc(usuarioId)
                : orcamentoRepository.findByUsuarioIdAndCategoriaIdOrderByCompetenciaInicioDesc(usuarioId, categoriaId);
        return orcamentos.stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public OrcamentoResponse criar(Long usuarioId, OrcamentoRequest request) {
        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        exigirCategoriaDeDespesaAtiva(categoria);
        if (orcamentoRepository.existsByUsuarioIdAndCategoriaIdAndCompetenciaInicio(
                usuarioId, categoria.getId(), request.competenciaInicio())) {
            throw duplicado(categoria, request.competenciaInicio());
        }
        Orcamento o = new Orcamento();
        o.setUsuario(categoria.getUsuario());
        o.setCategoria(categoria);
        o.setValorLimite(Dinheiro.normalizar(request.valorLimite()));
        o.setCompetenciaInicio(request.competenciaInicio());
        return mapper.toResponse(orcamentoRepository.save(o));
    }

    @Transactional
    public OrcamentoResponse atualizar(Long usuarioId, Long id, OrcamentoRequest request) {
        Orcamento o = buscar(usuarioId, id);
        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        if (!categoria.getId().equals(o.getCategoria().getId())) {
            exigirCategoriaDeDespesaAtiva(categoria);
        }
        if (orcamentoRepository.existsByUsuarioIdAndCategoriaIdAndCompetenciaInicioAndIdNot(
                usuarioId, categoria.getId(), request.competenciaInicio(), id)) {
            throw duplicado(categoria, request.competenciaInicio());
        }
        o.setCategoria(categoria);
        o.setValorLimite(Dinheiro.normalizar(request.valorLimite()));
        o.setCompetenciaInicio(request.competenciaInicio());
        return mapper.toResponse(o);
    }

    @Transactional
    public void remover(Long usuarioId, Long id) {
        orcamentoRepository.delete(buscar(usuarioId, id));
    }

    /** Situação dos orçamentos vigentes na competência (carrega os gastos do mês). */
    @Transactional(readOnly = true)
    public List<SituacaoOrcamentoResponse> situacoes(Long usuarioId, YearMonth competencia) {
        return situacoes(usuarioId, competencia, lancamentoRepository.somarPorCategoria(usuarioId, competencia));
    }

    /**
     * Situação dos orçamentos vigentes na competência a partir dos totais do mês já carregados
     * ({@code LancamentoRepository.somarPorCategoria}); só as despesas contam como gasto. Inclui
     * categorias com orçamento vigente e nenhum gasto. Ordenado pelo nome da categoria.
     */
    @Transactional(readOnly = true)
    public List<SituacaoOrcamentoResponse> situacoes(Long usuarioId, YearMonth competencia,
                                                     List<TotalPorCategoria> totaisDoMes) {
        Map<Long, Orcamento> vigentes = new HashMap<>();
        for (Orcamento o : orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(usuarioId, competencia)) {
            vigentes.merge(o.getCategoria().getId(), o,
                    (a, b) -> a.getCompetenciaInicio().isAfter(b.getCompetenciaInicio()) ? a : b);
        }
        if (vigentes.isEmpty()) {
            return List.of();
        }
        Map<Long, BigDecimal> gastos = new HashMap<>();
        for (TotalPorCategoria t : totaisDoMes) {
            if (t.tipo() == TipoLancamento.DESPESA) {
                gastos.merge(t.categoriaId(), t.total(), BigDecimal::add);
            }
        }
        BigDecimal alerta = configuracao(usuarioId).getAlertaOrcamentoPct();
        return vigentes.values().stream()
                .map(o -> situacao(o, gastos.getOrDefault(o.getCategoria().getId(), BigDecimal.ZERO), alerta))
                .sorted(Comparator.comparing(SituacaoOrcamentoResponse::nome).thenComparing(SituacaoOrcamentoResponse::categoriaId))
                .toList();
    }

    private static SituacaoOrcamentoResponse situacao(Orcamento o, BigDecimal gasto, BigDecimal alertaPct) {
        BigDecimal limite = o.getValorLimite();
        // Compara sem arredondar: gasto/limite ≥ pct/100 ⇔ gasto×100 ≥ limite×pct.
        BigDecimal gastoPct = gasto.multiply(CEM);
        SituacaoOrcamento situacao;
        if (gastoPct.compareTo(limite.multiply(CEM)) >= 0) {
            situacao = SituacaoOrcamento.ESTOURADO;
        } else if (gastoPct.compareTo(limite.multiply(alertaPct)) >= 0) {
            situacao = SituacaoOrcamento.ATENCAO;
        } else {
            situacao = SituacaoOrcamento.DENTRO;
        }
        return new SituacaoOrcamentoResponse(o.getCategoria().getId(), o.getCategoria().getNome(),
                Dinheiro.normalizar(limite), Dinheiro.normalizar(gasto), Dinheiro.percentual(gasto, limite), situacao);
    }

    private Orcamento buscar(Long usuarioId, Long id) {
        return orcamentoRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Orçamento não encontrado."));
    }

    private ConfiguracaoFinanceira configuracao(Long usuarioId) {
        return configuracaoRepository.findByUsuarioId(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Configuração financeira não encontrada."));
    }

    /** RF33: somente categorias de despesa; RN05: categoria inativa não recebe novos vínculos. */
    private static void exigirCategoriaDeDespesaAtiva(Categoria categoria) {
        if (categoria.getTipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException("CATEGORIA_NAO_DESPESA",
                    "Orçamento só pode ser definido para categorias de despesa.");
        }
        if (!categoria.isAtiva()) {
            throw new RegraNegocioException("CATEGORIA_INATIVA",
                    "A categoria '" + categoria.getNome() + "' está inativa e não pode receber orçamento.");
        }
    }

    private static ConflitoException duplicado(Categoria categoria, YearMonth competenciaInicio) {
        return new ConflitoException("ORCAMENTO_DUPLICADO", "Já existe orçamento para '" + categoria.getNome()
                + "' com início em " + competenciaInicio + ".");
    }
}
