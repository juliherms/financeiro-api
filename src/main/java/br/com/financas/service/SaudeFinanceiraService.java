package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.config.SaudeFinanceiraProperties;
import br.com.financas.dto.response.IndicadorSaudeResponse;
import br.com.financas.dto.response.SaudeFinanceiraResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.enums.Classificacao;
import br.com.financas.model.enums.CodigoIndicador;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.model.enums.UnidadeIndicador;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCompetencia;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Indicadores de saúde financeira (RF39, PRD §5.4). Os limites vêm de {@link SaudeFinanceiraProperties}
 * ({@code financas.saude}). Sem receitas, os indicadores percentuais são {@code null} e CRITICO.
 *
 * <p>Reserva de emergência = saldo acumulado da competência ÷ média mensal das despesas nos últimos K
 * meses (K = {@code mesesMediaVariaveis}) terminando na competência, dividida pelos meses desse intervalo
 * que têm lançamentos. Sem despesas no período a reserva não é mensurável: valor {@code null}, SAUDAVEL se o
 * saldo acumulado for positivo e CRITICO caso contrário.
 */
@Service
public class SaudeFinanceiraService {

    private final SaldoService saldoService;
    private final LancamentoRepository lancamentoRepository;
    private final MaterializacaoRecorrenciaService materializacao;
    private final ConfiguracaoFinanceiraRepository configuracaoRepository;
    private final SaudeFinanceiraProperties limites;
    private final Clock clock;

    public SaudeFinanceiraService(SaldoService saldoService, LancamentoRepository lancamentoRepository,
                                  MaterializacaoRecorrenciaService materializacao,
                                  ConfiguracaoFinanceiraRepository configuracaoRepository,
                                  SaudeFinanceiraProperties limites, Clock clock) {
        this.saldoService = saldoService;
        this.lancamentoRepository = lancamentoRepository;
        this.materializacao = materializacao;
        this.configuracaoRepository = configuracaoRepository;
        this.limites = limites;
        this.clock = clock;
    }

    /** Indicadores da competência; {@code null} = último mês fechado (RN07). */
    @Transactional(readOnly = true)
    public SaudeFinanceiraResponse obter(Long usuarioId, YearMonth competencia) {
        YearMonth mes = competencia != null ? competencia : YearMonth.now(clock).minusMonths(1);
        materializacao.garantir(usuarioId, mes);

        SaldoService.MovimentoMensal movimento = saldoService.movimentoPorMes(usuarioId, mes, mes).get(mes);
        BigDecimal receitas = movimento.receitas().total();

        List<IndicadorSaudeResponse> indicadores = List.of(
                taxaDePoupanca(movimento, receitas),
                comprometimentoComFixos(movimento, receitas),
                comprometimentoComDividas(percentualDeDividas(usuarioId, mes, receitas)),
                reservaDeEmergencia(usuarioId, mes));

        int pontos = indicadores.stream().mapToInt(i -> i.classificacao().pontos()).sum();
        // Pontuação máxima = 2 pontos × quantidade de indicadores.
        BigDecimal score = BigDecimal.valueOf(pontos * 100L)
                .divide(BigDecimal.valueOf(2L * indicadores.size()), Dinheiro.ESCALA, Dinheiro.ARREDONDAMENTO);
        return new SaudeFinanceiraResponse(mes, indicadores, score, classificacaoGeral(score));
    }

    /**
     * Despesas de categorias de dívida ÷ receitas da competência, em %, ou {@code null} se não há receitas.
     * Também usado pelo alerta de endividamento elevado.
     */
    @Transactional(readOnly = true)
    public BigDecimal percentualDeDividas(Long usuarioId, YearMonth competencia) {
        BigDecimal receitas = saldoService.movimentoPorMes(usuarioId, competencia, competencia)
                .get(competencia).receitas().total();
        return percentualDeDividas(usuarioId, competencia, receitas);
    }

    private BigDecimal percentualDeDividas(Long usuarioId, YearMonth competencia, BigDecimal receitas) {
        BigDecimal dividas = lancamentoRepository.somarDespesasDeDividas(usuarioId, competencia);
        return Dinheiro.percentual(dividas == null ? BigDecimal.ZERO : dividas, receitas);
    }

    // ---------- indicadores ----------

    private IndicadorSaudeResponse taxaDePoupanca(SaldoService.MovimentoMensal movimento, BigDecimal receitas) {
        BigDecimal taxa = Dinheiro.percentual(movimento.saldoMes(), receitas);
        Classificacao classificacao;
        if (taxa == null) {
            classificacao = Classificacao.CRITICO;
        } else {
            classificacao = porMinimo(taxa, limites.taxaPoupanca().saudavelMin(), limites.taxaPoupanca().atencaoMin());
        }
        return new IndicadorSaudeResponse(CodigoIndicador.TAXA_POUPANCA, taxa, UnidadeIndicador.PERCENTUAL, classificacao);
    }

    private IndicadorSaudeResponse comprometimentoComFixos(SaldoService.MovimentoMensal movimento, BigDecimal receitas) {
        BigDecimal valor = Dinheiro.percentual(movimento.despesas().fixas(), receitas);
        Classificacao classificacao = valor == null ? Classificacao.CRITICO
                : porMaximo(valor, limites.custosFixos().saudavelMax(), limites.custosFixos().atencaoMax());
        return new IndicadorSaudeResponse(CodigoIndicador.COMPROMETIMENTO_FIXOS, valor,
                UnidadeIndicador.PERCENTUAL, classificacao);
    }

    private IndicadorSaudeResponse comprometimentoComDividas(BigDecimal valor) {
        Classificacao classificacao = valor == null ? Classificacao.CRITICO
                : porMaximo(valor, limites.dividas().saudavelMax(), limites.dividas().atencaoMax());
        return new IndicadorSaudeResponse(CodigoIndicador.COMPROMETIMENTO_DIVIDAS, valor,
                UnidadeIndicador.PERCENTUAL, classificacao);
    }

    private IndicadorSaudeResponse reservaDeEmergencia(Long usuarioId, YearMonth mes) {
        BigDecimal saldo = saldoService.saldoAcumulado(usuarioId, mes);
        BigDecimal media = mediaMensalDeDespesas(usuarioId, mes);
        if (media.signum() == 0) {
            Classificacao classificacao = saldo.signum() > 0 ? Classificacao.SAUDAVEL : Classificacao.CRITICO;
            return new IndicadorSaudeResponse(CodigoIndicador.RESERVA_EMERGENCIA, null, UnidadeIndicador.MESES, classificacao);
        }
        BigDecimal meses = saldo.divide(media, Dinheiro.ESCALA, Dinheiro.ARREDONDAMENTO);
        Classificacao classificacao = porMinimo(meses, limites.reservaEmergencia().saudavelMin(),
                limites.reservaEmergencia().atencaoMin());
        return new IndicadorSaudeResponse(CodigoIndicador.RESERVA_EMERGENCIA, meses, UnidadeIndicador.MESES, classificacao);
    }

    private BigDecimal mediaMensalDeDespesas(Long usuarioId, YearMonth ate) {
        ConfiguracaoFinanceira config = configuracaoRepository.findByUsuarioId(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Configuração financeira não encontrada."));
        YearMonth de = ate.minusMonths(config.getMesesMediaVariaveis() - 1L);
        List<TotalPorCompetencia> linhas = lancamentoRepository.somarPorCompetencia(usuarioId, de, ate);
        long mesesComLancamento = linhas.stream().map(TotalPorCompetencia::competencia).distinct().count();
        if (mesesComLancamento == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = linhas.stream().filter(l -> l.tipo() == TipoLancamento.DESPESA)
                .map(TotalPorCompetencia::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.divide(BigDecimal.valueOf(mesesComLancamento), Dinheiro.ESCALA, Dinheiro.ARREDONDAMENTO);
    }

    // ---------- classificação ----------

    /** Quanto maior, melhor: ≥ saudável → SAUDAVEL; ≥ atenção → ATENCAO; senão CRITICO. */
    private static Classificacao porMinimo(BigDecimal valor, BigDecimal saudavelMin, BigDecimal atencaoMin) {
        if (valor.compareTo(saudavelMin) >= 0) {
            return Classificacao.SAUDAVEL;
        }
        return valor.compareTo(atencaoMin) >= 0 ? Classificacao.ATENCAO : Classificacao.CRITICO;
    }

    /** Quanto menor, melhor: ≤ saudável → SAUDAVEL; ≤ atenção → ATENCAO; senão CRITICO. */
    private static Classificacao porMaximo(BigDecimal valor, BigDecimal saudavelMax, BigDecimal atencaoMax) {
        if (valor.compareTo(saudavelMax) <= 0) {
            return Classificacao.SAUDAVEL;
        }
        return valor.compareTo(atencaoMax) <= 0 ? Classificacao.ATENCAO : Classificacao.CRITICO;
    }

    private Classificacao classificacaoGeral(BigDecimal score) {
        return porMinimo(score, limites.score().saudavelMin(), limites.score().atencaoMin());
    }
}
