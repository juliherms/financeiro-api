package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.Confiabilidade;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaCompetencia;
import br.com.financas.repository.RecorrenciaRepository;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.repository.TotalVariavelCategoria;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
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
class ProjecaoServiceTest {

    /** "Hoje" = 2026-12-06. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth DEZ = YearMonth.of(2026, 12);
    private static final YearMonth JUL_2027 = YearMonth.of(2027, 7);
    private static final long MERCADO = 10L;
    private static final long SALARIO_BONUS = 20L;

    @Mock LancamentoRepository lancamentoRepository;
    @Mock RecorrenciaRepository recorrenciaRepository;
    @Mock ConfiguracaoFinanceiraRepository configuracaoRepository;
    @Mock SaldoService saldoService;

    ProjecaoService service;
    ConfiguracaoFinanceira config;
    List<Recorrencia> recorrencias;

    @BeforeEach
    void setUp() {
        config = new ConfiguracaoFinanceira();
        config.setSaldoInicial(BigDecimal.ZERO);
        config.setCompetenciaSaldoInicial(YearMonth.of(2025, 1));
        config.setMesesMediaVariaveis(3);
        config.setHorizonteProjecaoMeses(12);
        config.setIncluirReceitasVariaveis(false);
        config.setAjusteOtimistaPct(new BigDecimal("10.00"));
        config.setAjustePessimistaPct(new BigDecimal("15.00"));
        recorrencias = new ArrayList<>();

        when(configuracaoRepository.findByUsuarioId(1L)).thenReturn(Optional.of(config));
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(recorrencias);
        when(saldoService.saldoAcumulado(1L, YearMonth.of(2026, 11))).thenReturn(new BigDecimal("1500.00"));
        when(lancamentoRepository.somarPorCompetencia(any(), any(), any())).thenReturn(List.of());
        when(lancamentoRepository.somarVariaveisPorCategoria(any(), any(), any())).thenReturn(List.of());
        when(lancamentoRepository.somarVariaveisRealizadasPorCategoria(any(), any(), any())).thenReturn(List.of());
        when(lancamentoRepository.findRecorrenciaCompetencias(any(), any(), any())).thenReturn(List.of());
        service = new ProjecaoService(lancamentoRepository, recorrenciaRepository, configuracaoRepository,
                saldoService, CLOCK);
    }

    // ---------- exemplo numérico do PRD §5.3 ----------

    /**
     * Salário 6.000; aluguel 1.800; parcela de financiamento 900 até 06/2027; academia 120; média de
     * variáveis 2.200; saldo acumulado em 11/2026 = 1.500.
     */
    private void cenarioDoPrd() {
        recorrencias.add(recorrencia(1L, TipoLancamento.RECEITA, Natureza.FIXA, "6000", true));
        recorrencias.add(recorrencia(2L, TipoLancamento.DESPESA, Natureza.FIXA, "1800", true));
        recorrencias.add(recorrencia(3L, TipoLancamento.DESPESA, Natureza.FIXA, "120", true));
        // Parcelas já geradas: 12/2026 a 06/2027.
        List<TotalPorCompetencia> parcelas = new ArrayList<>();
        for (YearMonth m = DEZ; !m.isAfter(YearMonth.of(2027, 6)); m = m.plusMonths(1)) {
            parcelas.add(new TotalPorCompetencia(m, TipoLancamento.DESPESA, Natureza.FIXA,
                    StatusLancamento.PREVISTO, new BigDecimal("900.00")));
        }
        when(lancamentoRepository.somarPorCompetencia(1L, DEZ, DEZ.plusMonths(11))).thenReturn(parcelas);
        historico(3, variavel(MERCADO, "2026-09", TipoLancamento.DESPESA, "2200"),
                variavel(MERCADO, "2026-10", TipoLancamento.DESPESA, "2200"),
                variavel(MERCADO, "2026-11", TipoLancamento.DESPESA, "2200"));
    }

    @Test
    void reproduzOExemploNumericoDoPrd() {
        cenarioDoPrd();

        ProjecaoResponse r = service.projetar(1L, null);

        assertThat(r.saldoAcumuladoInicial()).isEqualByComparingTo("1500.00");
        assertThat(r.cenarios().keySet()).containsExactly(Cenario.BASE, Cenario.OTIMISTA, Cenario.PESSIMISTA);
        assertThat(r.cenarios().get(Cenario.BASE)).hasSize(12);

        MesProjetadoResponse baseDez = mes(r, Cenario.BASE, DEZ);
        assertThat(baseDez.receitasFixas()).isEqualByComparingTo("6000.00");
        assertThat(baseDez.receitasVariaveis()).isEqualByComparingTo("0.00");
        assertThat(baseDez.despesasFixas()).isEqualByComparingTo("2820.00"); // 1800 + 900 + 120
        assertThat(baseDez.despesasVariaveis()).isEqualByComparingTo("2200.00");
        assertThat(baseDez.saldoMes()).isEqualByComparingTo("980.00");
        assertThat(baseDez.saldoAcumulado()).isEqualByComparingTo("2480.00");
        assertThat(baseDez.confiabilidade()).isEqualTo(Confiabilidade.ALTA);

        MesProjetadoResponse pessimistaDez = mes(r, Cenario.PESSIMISTA, DEZ);
        assertThat(pessimistaDez.despesasVariaveis()).isEqualByComparingTo("2530.00"); // 2200 × 1,15
        assertThat(pessimistaDez.saldoMes()).isEqualByComparingTo("650.00");

        MesProjetadoResponse otimistaDez = mes(r, Cenario.OTIMISTA, DEZ);
        assertThat(otimistaDez.despesasVariaveis()).isEqualByComparingTo("1980.00"); // 2200 × 0,90
        assertThat(otimistaDez.saldoMes()).isEqualByComparingTo("1200.00");

        // Financiamento quitado: o saldo do mês sobe para +1.880.
        MesProjetadoResponse baseJul = mes(r, Cenario.BASE, JUL_2027);
        assertThat(baseJul.despesasFixas()).isEqualByComparingTo("1920.00");
        assertThat(baseJul.saldoMes()).isEqualByComparingTo("1880.00");
        assertThat(mes(r, Cenario.BASE, YearMonth.of(2027, 6)).saldoMes()).isEqualByComparingTo("980.00");
    }

    @Test
    void saldoAcumuladoSomaMesAMesAPartirDoSaldoRealDoMesAnterior() {
        cenarioDoPrd();

        List<MesProjetadoResponse> base = service.projetar(1L, null).cenarios().get(Cenario.BASE).subList(0, 3);

        assertThat(base).extracting(MesProjetadoResponse::saldoAcumulado)
                .usingElementComparator(java.util.Comparator.<BigDecimal>naturalOrder())
                .containsExactly(new BigDecimal("2480"), new BigDecimal("3460"), new BigDecimal("4440"));
    }

    // ---------- estimativa de variáveis ----------

    @Test
    void jaLancadoNoMesCorrenteNaoEContadoEmDobro() {
        historico(3, variavel(MERCADO, "2026-10", TipoLancamento.DESPESA, "6600"));
        // Média 6600/3 = 2200; já lançado em 12/2026: 500 (existente entra com valor real).
        when(lancamentoRepository.somarPorCompetencia(1L, DEZ, DEZ)).thenReturn(List.of(
                new TotalPorCompetencia(DEZ, TipoLancamento.DESPESA, Natureza.VARIAVEL,
                        StatusLancamento.REALIZADO, new BigDecimal("500.00"))));
        when(lancamentoRepository.somarVariaveisPorCategoria(1L, DEZ, DEZ)).thenReturn(List.of(
                new TotalVariavelCategoria(MERCADO, DEZ, TipoLancamento.DESPESA, new BigDecimal("500.00"))));

        MesProjetadoResponse base = mes(service.projetar(1L, 1), Cenario.BASE, DEZ);
        MesProjetadoResponse pessimista = mes(service.projetar(1L, 1), Cenario.PESSIMISTA, DEZ);

        assertThat(base.despesasVariaveis()).isEqualByComparingTo("2200.00"); // 500 + (2200 − 500)
        // Cenário só ajusta a parcela estimada: 500 + 1700 × 1,15 = 2455.
        assertThat(pessimista.despesasVariaveis()).isEqualByComparingTo("2455.00");
    }

    @Test
    void lancadoAcimaDaMediaNaoGeraEstimativaNegativa() {
        historico(3, variavel(MERCADO, "2026-10", TipoLancamento.DESPESA, "3000")); // média 1000
        YearMonth jan = DEZ.plusMonths(1);
        when(lancamentoRepository.somarPorCompetencia(1L, DEZ, jan)).thenReturn(List.of(
                new TotalPorCompetencia(jan, TipoLancamento.DESPESA, Natureza.VARIAVEL,
                        StatusLancamento.PREVISTO, new BigDecimal("1500.00"))));
        when(lancamentoRepository.somarVariaveisPorCategoria(1L, DEZ, jan)).thenReturn(List.of(
                new TotalVariavelCategoria(MERCADO, jan, TipoLancamento.DESPESA, new BigDecimal("1500.00"))));

        ProjecaoResponse r = service.projetar(1L, 2);

        assertThat(mes(r, Cenario.BASE, jan).despesasVariaveis()).isEqualByComparingTo("1500.00");
        assertThat(mes(r, Cenario.PESSIMISTA, jan).despesasVariaveis()).isEqualByComparingTo("1500.00");
        assertThat(mes(r, Cenario.BASE, DEZ).despesasVariaveis()).isEqualByComparingTo("1000.00");
    }

    @Test
    void mediaDivideSomentePeloNumeroDeMesesFechadosComHistorico() {
        // K = 3, mas só 2 meses fechados têm lançamentos: média = 3000 ÷ 2.
        historico(2, variavel(MERCADO, "2026-10", TipoLancamento.DESPESA, "1000"),
                variavel(MERCADO, "2026-11", TipoLancamento.DESPESA, "2000"));

        ProjecaoResponse r = service.projetar(1L, 1);

        assertThat(mes(r, Cenario.BASE, DEZ).despesasVariaveis()).isEqualByComparingTo("1500.00");
        assertThat(mes(r, Cenario.BASE, DEZ).confiabilidade()).isEqualTo(Confiabilidade.MEDIA);
    }

    @Test
    void semHistoricoNaoEstimaENaConfiabilidadeBaixa() {
        ProjecaoResponse r = service.projetar(1L, 2);

        assertThat(r.cenarios().get(Cenario.BASE)).allSatisfy(m -> {
            assertThat(m.despesasVariaveis()).isEqualByComparingTo("0.00");
            assertThat(m.confiabilidade()).isEqualTo(Confiabilidade.BAIXA);
        });
    }

    @Test
    void historicoDeUmMesTemConfiabilidadeMediaEDeTresAlta() {
        assertThat(Confiabilidade.paraHistorico(0)).isEqualTo(Confiabilidade.BAIXA);
        assertThat(Confiabilidade.paraHistorico(1)).isEqualTo(Confiabilidade.MEDIA);
        assertThat(Confiabilidade.paraHistorico(2)).isEqualTo(Confiabilidade.MEDIA);
        assertThat(Confiabilidade.paraHistorico(3)).isEqualTo(Confiabilidade.ALTA);
        assertThat(Confiabilidade.paraHistorico(12)).isEqualTo(Confiabilidade.ALTA);
    }

    // ---------- receitas variáveis ----------

    @Test
    void receitasVariaveisSoEntramSeConfiguradoEPessimistaAsZera() {
        historico(3, variavel(SALARIO_BONUS, "2026-10", TipoLancamento.RECEITA, "900")); // média 300
        ProjecaoResponse semFlag = service.projetar(1L, 1);
        assertThat(mes(semFlag, Cenario.BASE, DEZ).receitasVariaveis()).isEqualByComparingTo("0.00");

        config.setIncluirReceitasVariaveis(true);
        ProjecaoResponse r = service.projetar(1L, 1);

        assertThat(mes(r, Cenario.BASE, DEZ).receitasVariaveis()).isEqualByComparingTo("300.00");
        assertThat(mes(r, Cenario.OTIMISTA, DEZ).receitasVariaveis()).isEqualByComparingTo("300.00");
        assertThat(mes(r, Cenario.PESSIMISTA, DEZ).receitasVariaveis()).isEqualByComparingTo("0.00");
    }

    @Test
    void pessimistaZeraTambemReceitaVariavelJaLancada() {
        // Lançamento real de receita variável não é "estimado": permanece nos três cenários.
        when(lancamentoRepository.somarPorCompetencia(1L, DEZ, DEZ)).thenReturn(List.of(
                new TotalPorCompetencia(DEZ, TipoLancamento.RECEITA, Natureza.VARIAVEL,
                        StatusLancamento.REALIZADO, new BigDecimal("400.00"))));

        ProjecaoResponse r = service.projetar(1L, 1);

        assertThat(mes(r, Cenario.PESSIMISTA, DEZ).receitasVariaveis()).isEqualByComparingTo("400.00");
    }

    // ---------- recorrências virtuais ----------

    @Test
    void recorrenciaJaMaterializadaNaoEContadaEmDobro() {
        recorrencias.add(recorrencia(2L, TipoLancamento.DESPESA, Natureza.FIXA, "1800", true));
        when(lancamentoRepository.somarPorCompetencia(1L, DEZ, DEZ.plusMonths(1))).thenReturn(List.of(
                new TotalPorCompetencia(DEZ, TipoLancamento.DESPESA, Natureza.FIXA,
                        StatusLancamento.PREVISTO, new BigDecimal("1800.00"))));
        when(lancamentoRepository.findRecorrenciaCompetencias(1L, DEZ, DEZ.plusMonths(1)))
                .thenReturn(List.of(new RecorrenciaCompetencia(2L, DEZ)));

        ProjecaoResponse r = service.projetar(1L, 2);

        assertThat(mes(r, Cenario.BASE, DEZ).despesasFixas()).isEqualByComparingTo("1800.00");
        assertThat(mes(r, Cenario.BASE, DEZ.plusMonths(1)).despesasFixas()).isEqualByComparingTo("1800.00");
    }

    @Test
    void recorrenciaForaDaVigenciaOuComCategoriaInativaNaoEntra() {
        Recorrencia encerrada = recorrencia(1L, TipoLancamento.DESPESA, Natureza.FIXA, "100", true);
        encerrada.setCompetenciaFim(DEZ);
        Recorrencia futura = recorrencia(2L, TipoLancamento.DESPESA, Natureza.FIXA, "200", true);
        futura.setCompetenciaInicio(DEZ.plusMonths(2));
        Recorrencia categoriaInativa = recorrencia(3L, TipoLancamento.DESPESA, Natureza.FIXA, "400", false);
        recorrencias.addAll(List.of(encerrada, futura, categoriaInativa));

        List<MesProjetadoResponse> base = service.projetar(1L, 3).cenarios().get(Cenario.BASE);

        assertThat(base.get(0).despesasFixas()).isEqualByComparingTo("100.00");
        assertThat(base.get(1).despesasFixas()).isEqualByComparingTo("0.00");
        assertThat(base.get(2).despesasFixas()).isEqualByComparingTo("200.00");
    }

    // ---------- saldo acumulado e resumo ----------

    @Test
    void acumuladoFicaFixoAteACompetenciaDoSaldoInicial() {
        config.setCompetenciaSaldoInicial(DEZ.plusMonths(1));
        recorrencias.add(recorrencia(1L, TipoLancamento.RECEITA, Natureza.FIXA, "1000", true));

        List<MesProjetadoResponse> base = service.projetar(1L, 3).cenarios().get(Cenario.BASE);

        assertThat(base).extracting(MesProjetadoResponse::saldoAcumulado)
                .usingElementComparator(java.util.Comparator.<BigDecimal>naturalOrder())
                .containsExactly(new BigDecimal("1500"), new BigDecimal("2500"), new BigDecimal("3500"));
    }

    @Test
    void resumoApontaMenorSaldoAcumuladoEMesesNegativosDoBase() {
        recorrencias.add(recorrencia(1L, TipoLancamento.DESPESA, Natureza.FIXA, "1000", true));

        ProjecaoResponse r = service.projetar(1L, 4);

        // 1500 → 500 → −500 → −1500 → −2500 (a partir de 12/2026: 500, −500, −1500, −2500)
        assertThat(r.resumo().menorSaldoAcumuladoBase().competencia()).isEqualTo(DEZ.plusMonths(3));
        assertThat(r.resumo().menorSaldoAcumuladoBase().valor()).isEqualByComparingTo("-2500.00");
        assertThat(r.resumo().mesesComSaldoNegativoBase())
                .containsExactly(DEZ.plusMonths(1), DEZ.plusMonths(2), DEZ.plusMonths(3));
    }

    @Test
    void parametrosEcoamAConfiguracaoEGeradoEmUsaOClock() {
        ProjecaoResponse r = service.projetar(1L, 1);

        assertThat(r.parametros().mesesMediaVariaveis()).isEqualTo(3);
        assertThat(r.parametros().incluirReceitasVariaveis()).isFalse();
        assertThat(r.parametros().ajusteOtimistaPct()).isEqualByComparingTo("10");
        assertThat(r.parametros().ajustePessimistaPct()).isEqualByComparingTo("15");
        assertThat(r.geradoEm().toInstant()).isEqualTo(Instant.parse("2026-12-06T11:00:00Z"));
    }

    // ---------- horizonte e erros ----------

    @Test
    void semMesesUsaOHorizonteDaConfiguracao() {
        config.setHorizonteProjecaoMeses(5);

        assertThat(service.projetar(1L, null).cenarios().get(Cenario.BASE)).hasSize(5);
        assertThat(service.projetar(1L, 24).cenarios().get(Cenario.PESSIMISTA)).hasSize(24);
    }

    @Test
    void horizonteForaDeUmAVinteEQuatroRetorna422() {
        assertThatThrownBy(() -> service.projetar(1L, 0)).isInstanceOf(RegraNegocioException.class);
        assertThatThrownBy(() -> service.projetar(1L, 25)).isInstanceOf(RegraNegocioException.class);
    }

    @Test
    void configuracaoInexistenteRetorna404() {
        when(configuracaoRepository.findByUsuarioId(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.projetar(9L, 3)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- helpers ----------

    private void historico(int mesesComLancamento, TotalVariavelCategoria... realizadas) {
        YearMonth de = DEZ.minusMonths(3);
        YearMonth ate = DEZ.minusMonths(1);
        List<TotalPorCompetencia> meses = new ArrayList<>();
        for (int i = 0; i < mesesComLancamento; i++) {
            meses.add(new TotalPorCompetencia(ate.minusMonths(i), TipoLancamento.DESPESA, Natureza.FIXA,
                    StatusLancamento.REALIZADO, BigDecimal.TEN));
        }
        when(lancamentoRepository.somarPorCompetencia(1L, de, ate)).thenReturn(meses);
        when(lancamentoRepository.somarVariaveisRealizadasPorCategoria(1L, de, ate)).thenReturn(List.of(realizadas));
    }

    private static TotalVariavelCategoria variavel(long categoriaId, String competencia, TipoLancamento tipo,
                                                   String total) {
        return new TotalVariavelCategoria(categoriaId, YearMonth.parse(competencia), tipo, new BigDecimal(total));
    }

    private static Recorrencia recorrencia(long id, TipoLancamento tipo, Natureza natureza, String valor,
                                           boolean categoriaAtiva) {
        Categoria categoria = new Categoria();
        categoria.setTipo(tipo);
        categoria.setAtiva(categoriaAtiva);
        Recorrencia r = new Recorrencia();
        r.setId(id);
        r.setCategoria(categoria);
        r.setNatureza(natureza);
        r.setValor(new BigDecimal(valor));
        r.setDiaVencimento(5);
        r.setCompetenciaInicio(YearMonth.of(2025, 1));
        r.setAtiva(true);
        return r;
    }

    private static MesProjetadoResponse mes(ProjecaoResponse r, Cenario cenario, YearMonth competencia) {
        return r.cenarios().get(cenario).stream()
                .filter(m -> m.competencia().equals(competencia)).findFirst().orElseThrow();
    }
}
