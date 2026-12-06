package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.config.SaudeFinanceiraProperties;
import br.com.financas.dto.response.IndicadorSaudeResponse;
import br.com.financas.dto.response.SaudeFinanceiraResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.enums.Classificacao;
import br.com.financas.model.enums.CodigoIndicador;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.service.SaldoService.MovimentoMensal;
import br.com.financas.service.SaldoService.Totais;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SaudeFinanceiraServiceTest {

    /** "Hoje" = 2026-12-06; último mês fechado = 2026-11. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth NOV = YearMonth.of(2026, 11);

    @Mock SaldoService saldoService;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock MaterializacaoRecorrenciaService materializacao;
    @Mock ConfiguracaoFinanceiraRepository configuracaoRepository;

    SaudeFinanceiraService service;
    ConfiguracaoFinanceira config;

    @BeforeEach
    void setUp() {
        config = new ConfiguracaoFinanceira();
        config.setMesesMediaVariaveis(3);
        when(configuracaoRepository.findByUsuarioId(1L)).thenReturn(Optional.of(config));
        when(lancamentoRepository.somarPorCompetencia(any(), any(), any())).thenReturn(List.of());
        SaudeFinanceiraProperties limites = new SaudeFinanceiraProperties(
                new SaudeFinanceiraProperties.TaxaPoupanca(bd("20"), bd("10")),
                new SaudeFinanceiraProperties.CustosFixos(bd("50"), bd("70")),
                new SaudeFinanceiraProperties.Dividas(bd("30"), bd("40")),
                new SaudeFinanceiraProperties.ReservaEmergencia(bd("6"), bd("3")),
                new SaudeFinanceiraProperties.Score(bd("75"), bd("40")));
        service = new SaudeFinanceiraService(saldoService, lancamentoRepository, materializacao,
                configuracaoRepository, limites, CLOCK);
    }

    /** Exemplo do PRD: receitas 6.000; despesas 5.022 (fixas 2.820) → poupança 16,30%; fixos 47%; dívidas 15%; reserva 0,30. */
    private void exemploDoPrd() {
        mov(NOV, "6000", "0", "2820", "2202");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("1500.00"));
        when(lancamentoRepository.somarDespesasDeDividas(1L, NOV)).thenReturn(new BigDecimal("900.00"));
        // Média de despesas = 5.000 por mês em 3 meses → reserva 1500 / 5000 = 0,30.
        when(lancamentoRepository.somarPorCompetencia(1L, YearMonth.of(2026, 9), NOV)).thenReturn(List.of(
                linha("2026-09", TipoLancamento.DESPESA, "5000"),
                linha("2026-10", TipoLancamento.DESPESA, "5000"),
                linha("2026-11", TipoLancamento.DESPESA, "5000"),
                linha("2026-11", TipoLancamento.RECEITA, "6000")));
    }

    @Test
    void reproduzOExemploDoPrdComScoreEClassificacaoGeral() {
        exemploDoPrd();

        SaudeFinanceiraResponse r = service.obter(1L, NOV);

        assertThat(r.competencia()).isEqualTo(NOV);
        assertThat(indicador(r, CodigoIndicador.TAXA_POUPANCA).valor()).isEqualByComparingTo("16.30");
        assertThat(indicador(r, CodigoIndicador.TAXA_POUPANCA).classificacao()).isEqualTo(Classificacao.ATENCAO);
        assertThat(indicador(r, CodigoIndicador.COMPROMETIMENTO_FIXOS).valor()).isEqualByComparingTo("47.00");
        assertThat(indicador(r, CodigoIndicador.COMPROMETIMENTO_FIXOS).classificacao()).isEqualTo(Classificacao.SAUDAVEL);
        assertThat(indicador(r, CodigoIndicador.COMPROMETIMENTO_DIVIDAS).valor()).isEqualByComparingTo("15.00");
        assertThat(indicador(r, CodigoIndicador.COMPROMETIMENTO_DIVIDAS).classificacao()).isEqualTo(Classificacao.SAUDAVEL);
        assertThat(indicador(r, CodigoIndicador.RESERVA_EMERGENCIA).valor()).isEqualByComparingTo("0.30");
        assertThat(indicador(r, CodigoIndicador.RESERVA_EMERGENCIA).classificacao()).isEqualTo(Classificacao.CRITICO);
        // 1 + 2 + 2 + 0 = 5 pontos de 8 → 62,5 → ATENCAO.
        assertThat(r.score()).isEqualByComparingTo("62.50");
        assertThat(r.classificacaoGeral()).isEqualTo(Classificacao.ATENCAO);
    }

    @Test
    void semCompetenciaUsaOUltimoMesFechado() {
        exemploDoPrd();

        assertThat(service.obter(1L, null).competencia()).isEqualTo(NOV);
        verify(materializacao).garantir(1L, NOV);
    }

    @Test
    void receitaZeroDeixaPercentuaisNulosECriticos() {
        mov(NOV, "0", "0", "0", "300");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("100.00"));

        SaudeFinanceiraResponse r = service.obter(1L, NOV);

        for (CodigoIndicador c : List.of(CodigoIndicador.TAXA_POUPANCA, CodigoIndicador.COMPROMETIMENTO_FIXOS,
                CodigoIndicador.COMPROMETIMENTO_DIVIDAS)) {
            assertThat(indicador(r, c).valor()).isNull();
            assertThat(indicador(r, c).classificacao()).isEqualTo(Classificacao.CRITICO);
        }
    }

    @Test
    void limitesDeClassificacaoSaoInclusivosOndeOPrdDefine() {
        // Taxa de poupança (receita − despesa): 20% é SAUDAVEL e 10% é ATENCAO; 9,99% é CRITICO.
        assertThat(taxa("1000", "800")).isEqualTo(Classificacao.SAUDAVEL);
        assertThat(taxa("1000", "900")).isEqualTo(Classificacao.ATENCAO);
        assertThat(taxa("10000", "9001")).isEqualTo(Classificacao.CRITICO);
        // Custos fixos: 50% SAUDAVEL, > 50% a 70% ATENCAO, > 70% CRITICO.
        assertThat(fixos("1000", "500")).isEqualTo(Classificacao.SAUDAVEL);
        assertThat(fixos("1000", "500.10")).isEqualTo(Classificacao.ATENCAO);
        assertThat(fixos("1000", "700")).isEqualTo(Classificacao.ATENCAO);
        assertThat(fixos("1000", "700.10")).isEqualTo(Classificacao.CRITICO);
    }

    @Test
    void dividasEReservaClassificamPelosLimites() {
        mov(NOV, "1000", "0", "0", "0");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("6000.00"));
        when(lancamentoRepository.somarDespesasDeDividas(1L, NOV)).thenReturn(new BigDecimal("400.00"));
        when(lancamentoRepository.somarPorCompetencia(1L, YearMonth.of(2026, 9), NOV))
                .thenReturn(List.of(linha("2026-11", TipoLancamento.DESPESA, "1000")));

        SaudeFinanceiraResponse r = service.obter(1L, NOV);

        // 40% de dívidas está no limite de ATENÇÃO; reserva 6000 ÷ 1000 = 6,00 meses é SAUDAVEL.
        assertThat(indicador(r, CodigoIndicador.COMPROMETIMENTO_DIVIDAS).classificacao()).isEqualTo(Classificacao.ATENCAO);
        assertThat(indicador(r, CodigoIndicador.RESERVA_EMERGENCIA).valor()).isEqualByComparingTo("6.00");
        assertThat(indicador(r, CodigoIndicador.RESERVA_EMERGENCIA).classificacao()).isEqualTo(Classificacao.SAUDAVEL);
    }

    @Test
    void semDespesasNoPeriodoAReservaNaoEMensuravel() {
        mov(NOV, "1000", "0", "0", "0");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("50.00"));

        IndicadorSaudeResponse positivo = indicador(service.obter(1L, NOV), CodigoIndicador.RESERVA_EMERGENCIA);
        assertThat(positivo.valor()).isNull();
        assertThat(positivo.classificacao()).isEqualTo(Classificacao.SAUDAVEL);

        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("-50.00"));
        assertThat(indicador(service.obter(1L, NOV), CodigoIndicador.RESERVA_EMERGENCIA).classificacao())
                .isEqualTo(Classificacao.CRITICO);
    }

    @Test
    void scoreMaximoESaudavelEScoreMinimoECritico() {
        // Poupança 100%, fixos 0%, dívidas 0%, reserva positiva sem despesas → 8 pontos.
        mov(NOV, "1000", "0", "0", "0");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("10.00"));
        SaudeFinanceiraResponse otimo = service.obter(1L, NOV);
        assertThat(otimo.score()).isEqualByComparingTo("100.00");
        assertThat(otimo.classificacaoGeral()).isEqualTo(Classificacao.SAUDAVEL);

        mov(NOV, "0", "0", "0", "100");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(new BigDecimal("-10.00"));
        SaudeFinanceiraResponse pessimo = service.obter(1L, NOV);
        assertThat(pessimo.score()).isEqualByComparingTo("0.00");
        assertThat(pessimo.classificacaoGeral()).isEqualTo(Classificacao.CRITICO);
    }

    @Test
    void percentualDeDividasPublicoRetornaNuloSemReceitaEZeroSemDividas() {
        mov(NOV, "0", "0", "0", "0");
        assertThat(service.percentualDeDividas(1L, NOV)).isNull();

        mov(NOV, "1000", "0", "0", "0");
        when(lancamentoRepository.somarDespesasDeDividas(1L, NOV)).thenReturn(null);
        assertThat(service.percentualDeDividas(1L, NOV)).isEqualByComparingTo("0.00");

        when(lancamentoRepository.somarDespesasDeDividas(1L, NOV)).thenReturn(new BigDecimal("350.00"));
        assertThat(service.percentualDeDividas(1L, NOV)).isEqualByComparingTo("35.00");
    }

    @Test
    void configuracaoInexistenteRetorna404() {
        mov(NOV, "1000", "0", "0", "0");
        when(configuracaoRepository.findByUsuarioId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.obter(1L, NOV)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- helpers ----------

    private Classificacao taxa(String receitas, String despesas) {
        mov(NOV, receitas, "0", "0", despesas);
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(BigDecimal.ONE);
        return indicador(service.obter(1L, NOV), CodigoIndicador.TAXA_POUPANCA).classificacao();
    }

    private Classificacao fixos(String receitas, String despesasFixas) {
        mov(NOV, receitas, "0", despesasFixas, "0");
        when(saldoService.saldoAcumulado(1L, NOV)).thenReturn(BigDecimal.ONE);
        return indicador(service.obter(1L, NOV), CodigoIndicador.COMPROMETIMENTO_FIXOS).classificacao();
    }

    /** Receitas fixas e despesas fixas/variáveis do mês (realizado = total, previsto = 0). */
    private void mov(YearMonth mes, String receitasFixas, String receitasVariaveis, String despesasFixas,
                     String despesasVariaveis) {
        Totais receitas = new Totais(bd(receitasFixas), bd(receitasVariaveis), bd(receitasFixas).add(bd(receitasVariaveis)),
                BigDecimal.ZERO);
        Totais despesas = new Totais(bd(despesasFixas), bd(despesasVariaveis), bd(despesasFixas).add(bd(despesasVariaveis)),
                BigDecimal.ZERO);
        when(saldoService.movimentoPorMes(1L, mes, mes)).thenReturn(Map.of(mes, new MovimentoMensal(mes, receitas, despesas)));
    }

    private static IndicadorSaudeResponse indicador(SaudeFinanceiraResponse r, CodigoIndicador codigo) {
        return r.indicadores().stream().filter(i -> i.codigo() == codigo).findFirst().orElseThrow();
    }

    private static TotalPorCompetencia linha(String competencia, TipoLancamento tipo, String total) {
        return new TotalPorCompetencia(YearMonth.parse(competencia), tipo, Natureza.FIXA, StatusLancamento.REALIZADO, bd(total));
    }

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }
}
