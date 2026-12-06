package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.response.CategoriaResumoResponse;
import br.com.financas.dto.response.ResumoMensalResponse;
import br.com.financas.dto.response.SerieMensalResponse;
import br.com.financas.dto.response.TotaisResponse;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCategoria;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resumo mensal (RF27) e série mês a mês (RF28). */
@Service
public class ResumoService {

    /** Limite da série (RF28). */
    static final int MAXIMO_MESES_SERIE = 36;

    private final SaldoService saldoService;
    private final MaterializacaoRecorrenciaService materializacao;
    private final LancamentoRepository lancamentoRepository;
    private final OrcamentoService orcamentoService;

    public ResumoService(SaldoService saldoService, MaterializacaoRecorrenciaService materializacao,
                         LancamentoRepository lancamentoRepository, OrcamentoService orcamentoService) {
        this.saldoService = saldoService;
        this.materializacao = materializacao;
        this.lancamentoRepository = lancamentoRepository;
        this.orcamentoService = orcamentoService;
    }

    /**
     * Resumo de uma competência. Antes de agregar, garante a materialização das recorrências (RF19,
     * quando a competência é ≤ mês atual + 1).
     */
    @Transactional(readOnly = true)
    public ResumoMensalResponse obter(Long usuarioId, YearMonth competencia) {
        materializacao.garantir(usuarioId, competencia);

        SaldoService.MovimentoMensal movimento =
                saldoService.movimentoPorMes(usuarioId, competencia, competencia).get(competencia);
        BigDecimal acumulado = saldoService.saldoAcumulado(usuarioId, competencia);
        BigDecimal totalDespesas = movimento.despesas().total();

        List<TotalPorCategoria> totaisPorCategoria = lancamentoRepository.somarPorCategoria(usuarioId, competencia);
        List<CategoriaResumoResponse> porCategoria = totaisPorCategoria.stream()
                .map(c -> paraResponse(c, totalDespesas))
                .sorted(Comparator
                        .comparing((CategoriaResumoResponse c) -> c.tipo() == TipoLancamento.DESPESA ? 0 : 1)
                        .thenComparing(CategoriaResumoResponse::valor, Comparator.reverseOrder())
                        .thenComparing(CategoriaResumoResponse::nome))
                .toList();

        return new ResumoMensalResponse(
                competencia,
                paraResponse(movimento.receitas()),
                paraResponse(movimento.despesas()),
                Dinheiro.normalizar(movimento.saldoMes()),
                Dinheiro.normalizar(movimento.saldoMesRealizado()),
                acumulado,
                porCategoria,
                orcamentoService.situacoes(usuarioId, competencia, totaisPorCategoria));
    }

    /** Série mês a mês de [de, ate] (máx. 36 meses), com saldo do mês e acumulado. */
    @Transactional(readOnly = true)
    public List<SerieMensalResponse> serie(Long usuarioId, YearMonth de, YearMonth ate) {
        if (ate.isBefore(de)) {
            throw new RegraNegocioException("INTERVALO_INVALIDO",
                    "A competência final não pode ser anterior à inicial.");
        }
        if (ChronoUnit.MONTHS.between(de, ate) + 1 > MAXIMO_MESES_SERIE) {
            throw new RegraNegocioException("INTERVALO_MUITO_LONGO",
                    "O intervalo não pode exceder " + MAXIMO_MESES_SERIE + " meses.");
        }
        materializacao.garantirPeriodo(usuarioId, de, ate);

        return saldoService.serie(usuarioId, de, ate).stream()
                .map(s -> new SerieMensalResponse(
                        s.movimento().competencia(),
                        s.movimento().receitas().total(),
                        s.movimento().despesas().total(),
                        Dinheiro.normalizar(s.movimento().saldoMes()),
                        s.saldoAcumulado()))
                .toList();
    }

    private static TotaisResponse paraResponse(SaldoService.Totais t) {
        return new TotaisResponse(Dinheiro.normalizar(t.total()), t.fixas(), t.variaveis(), t.realizado(), t.previsto());
    }

    private static CategoriaResumoResponse paraResponse(TotalPorCategoria c, BigDecimal totalDespesas) {
        BigDecimal percentual = c.tipo() == TipoLancamento.DESPESA
                ? Dinheiro.percentual(c.total(), totalDespesas)
                : null;
        return new CategoriaResumoResponse(c.categoriaId(), c.nome(), c.tipo(), c.natureza(),
                Dinheiro.normalizar(c.total()), percentual);
    }
}
