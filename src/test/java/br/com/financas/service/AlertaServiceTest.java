package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.config.SaudeFinanceiraProperties;
import br.com.financas.dto.response.AlertaResponse;
import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.MetaProgressoResponse;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.dto.response.SituacaoOrcamentoResponse;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.CodigoAlerta;
import br.com.financas.model.enums.Confiabilidade;
import br.com.financas.model.enums.ReferenciaTipo;
import br.com.financas.model.enums.Severidade;
import br.com.financas.model.enums.SituacaoMeta;
import br.com.financas.model.enums.SituacaoOrcamento;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.model.enums.TipoMeta;
import br.com.financas.repository.LancamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AlertaServiceTest {

    /** "Hoje" = 2026-12-06. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth DEZ = YearMonth.of(2026, 12);

    @Mock ProjecaoService projecaoService;
    @Mock OrcamentoService orcamentoService;
    @Mock MetaService metaService;
    @Mock SaudeFinanceiraService saudeFinanceiraService;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock MaterializacaoRecorrenciaService materializacao;

    AlertaService service;

    @BeforeEach
    void setUp() {
        when(orcamentoService.situacoes(1L, DEZ)).thenReturn(List.of());
        when(metaService.listar(eq(1L), any(ProjecaoResponse.class))).thenReturn(List.of());
        when(lancamentoRepository.findByUsuarioIdAndTipoAndStatusAndDataBeforeOrderByDataAscIdAsc(
                any(), any(), any(), any())).thenReturn(List.of());
        SaudeFinanceiraProperties limites = new SaudeFinanceiraProperties(
                new SaudeFinanceiraProperties.TaxaPoupanca(bd("20"), bd("10")),
                new SaudeFinanceiraProperties.CustosFixos(bd("50"), bd("70")),
                new SaudeFinanceiraProperties.Dividas(bd("30"), bd("40")),
                new SaudeFinanceiraProperties.ReservaEmergencia(bd("6"), bd("3")),
                new SaudeFinanceiraProperties.Score(bd("75"), bd("40")));
        service = new AlertaService(projecaoService, orcamentoService, metaService, saudeFinanceiraService,
                lancamentoRepository, materializacao, limites, CLOCK);
        projecao(new String[][] {{"1000", "1000"}, {"1000", "2000"}}, new String[] {"1000", "2000"});
    }

    @Test
    void semProblemasNaoHaAlertasEAMaterializacaoDoMesCorrenteEGarantida() {
        assertThat(service.listar(1L)).isEmpty();
        verify(materializacao).garantir(1L, null);
    }

    @Test
    void saldoMensalNegativoNoBaseGeraAlertaAltaPorMes() {
        projecao(new String[][] {{"-100", "900"}, {"500", "1400"}, {"-50", "1350"}}, new String[] {"900", "1400", "1350"});

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).hasSize(2).allSatisfy(a -> {
            assertThat(a.codigo()).isEqualTo(CodigoAlerta.SALDO_MENSAL_NEGATIVO_PROJETADO);
            assertThat(a.severidade()).isEqualTo(Severidade.ALTA);
        });
        assertThat(alertas).extracting(AlertaResponse::competencia).containsExactly(DEZ, DEZ.plusMonths(2));
        assertThat(alertas.get(0).mensagem()).contains("12/2026").contains("R$").contains("100,00");
    }

    @Test
    void saldoAcumuladoNegativoNoBaseEMaisGraveEVemPrimeiro() {
        projecao(new String[][] {{"-100", "-100"}, {"-100", "-200"}}, new String[] {"-100", "-200"});

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).extracting(AlertaResponse::codigo).containsExactly(
                CodigoAlerta.SALDO_ACUMULADO_NEGATIVO_PROJETADO, CodigoAlerta.SALDO_ACUMULADO_NEGATIVO_PROJETADO,
                CodigoAlerta.SALDO_MENSAL_NEGATIVO_PROJETADO, CodigoAlerta.SALDO_MENSAL_NEGATIVO_PROJETADO);
        assertThat(alertas.get(0).severidade()).isEqualTo(Severidade.CRITICA);
        assertThat(alertas.get(0).competencia()).isEqualTo(DEZ);
        assertThat(alertas.get(1).competencia()).isEqualTo(DEZ.plusMonths(1));
    }

    @Test
    void riscoPessimistaSoQuandoOAcumuladoNegativoApenasNoPessimista() {
        // BASE sempre ≥ 0; PESSIMISTA negativo no 2º mês.
        projecao(new String[][] {{"500", "500"}, {"500", "1000"}}, new String[] {"100", "-50"});

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).singleElement().satisfies(a -> {
            assertThat(a.codigo()).isEqualTo(CodigoAlerta.RISCO_CENARIO_PESSIMISTA);
            assertThat(a.severidade()).isEqualTo(Severidade.MEDIA);
            assertThat(a.competencia()).isEqualTo(DEZ.plusMonths(1));
        });
    }

    @Test
    void acumuladoNegativoNoBaseNaoGeraAlertaDeRiscoPessimistaNoMesmoMes() {
        projecao(new String[][] {{"100", "-10"}}, new String[] {"-500"});

        assertThat(service.listar(1L)).extracting(AlertaResponse::codigo)
                .contains(CodigoAlerta.SALDO_ACUMULADO_NEGATIVO_PROJETADO)
                .doesNotContain(CodigoAlerta.RISCO_CENARIO_PESSIMISTA);
    }

    @Test
    void orcamentosEmAtencaoEEstouradoGeramAlertasComReferenciaDaCategoria() {
        when(orcamentoService.situacoes(1L, DEZ)).thenReturn(List.of(
                orcamento(10L, "Alimentação", "1500", "1320", "88.00", SituacaoOrcamento.ATENCAO),
                orcamento(11L, "Lazer", "300", "350", "116.67", SituacaoOrcamento.ESTOURADO),
                orcamento(12L, "Transporte", "400", "100", "25.00", SituacaoOrcamento.DENTRO)));

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).extracting(AlertaResponse::codigo)
                .containsExactly(CodigoAlerta.ORCAMENTO_ESTOURADO, CodigoAlerta.ORCAMENTO_ATENCAO);
        assertThat(alertas.get(0).severidade()).isEqualTo(Severidade.ALTA);
        assertThat(alertas.get(0).referenciaTipo()).isEqualTo(ReferenciaTipo.CATEGORIA);
        assertThat(alertas.get(0).referenciaId()).isEqualTo(11L);
        assertThat(alertas.get(0).mensagem()).contains("Lazer").contains("estourou");
        assertThat(alertas.get(1).severidade()).isEqualTo(Severidade.BAIXA);
        assertThat(alertas.get(1).competencia()).isEqualTo(DEZ);
    }

    @Test
    void endividamentoAcimaDoLimiteSaudavelGeraAlertaMasNoLimiteNao() {
        when(saudeFinanceiraService.percentualDeDividas(1L, DEZ)).thenReturn(new BigDecimal("30.00"));
        assertThat(service.listar(1L)).isEmpty();

        when(saudeFinanceiraService.percentualDeDividas(1L, DEZ)).thenReturn(new BigDecimal("30.01"));
        assertThat(service.listar(1L)).singleElement().satisfies(a -> {
            assertThat(a.codigo()).isEqualTo(CodigoAlerta.ENDIVIDAMENTO_ELEVADO);
            assertThat(a.severidade()).isEqualTo(Severidade.ALTA);
            assertThat(a.mensagem()).contains("30.01%").contains("30%");
        });

        when(saudeFinanceiraService.percentualDeDividas(1L, DEZ)).thenReturn(null); // sem receita
        assertThat(service.listar(1L)).isEmpty();
    }

    @Test
    void somenteMetasAtrasadasGeramAlertaComReferenciaDaMeta() {
        when(metaService.listar(eq(1L), any(ProjecaoResponse.class))).thenReturn(List.of(
                meta(1L, "Viagem", SituacaoMeta.ATRASADA, YearMonth.of(2027, 8), LocalDate.of(2027, 3, 1)),
                meta(2L, "Reserva", SituacaoMeta.NO_PRAZO, YearMonth.of(2027, 1), null),
                meta(3L, "Casa", SituacaoMeta.INATINGIVEL_NO_HORIZONTE, null, null),
                new MetaResponse(4L, "Inativa", TipoMeta.VALOR_ACUMULADO, null, bd("100"), null, false, null)));

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).singleElement().satisfies(a -> {
            assertThat(a.codigo()).isEqualTo(CodigoAlerta.META_ATRASADA);
            assertThat(a.severidade()).isEqualTo(Severidade.MEDIA);
            assertThat(a.referenciaTipo()).isEqualTo(ReferenciaTipo.META);
            assertThat(a.referenciaId()).isEqualTo(1L);
            assertThat(a.mensagem()).contains("Viagem").contains("08/2027").contains("01/03/2027");
        });
    }

    @Test
    void despesasPrevistasVencidasGeramUmAlertaPorLancamentoComACompetenciaDele() {
        when(lancamentoRepository.findByUsuarioIdAndTipoAndStatusAndDataBeforeOrderByDataAscIdAsc(
                1L, TipoLancamento.DESPESA, StatusLancamento.PREVISTO, LocalDate.of(2026, 12, 6)))
                .thenReturn(List.of(vencido(5L, "Aluguel", "1800.00", LocalDate.of(2026, 11, 10)),
                        vencido(6L, "Luz", "245.90", LocalDate.of(2026, 12, 3))));

        List<AlertaResponse> alertas = service.listar(1L);

        assertThat(alertas).hasSize(2).allSatisfy(a -> {
            assertThat(a.codigo()).isEqualTo(CodigoAlerta.LANCAMENTO_VENCIDO);
            assertThat(a.severidade()).isEqualTo(Severidade.MEDIA);
            assertThat(a.referenciaTipo()).isEqualTo(ReferenciaTipo.LANCAMENTO);
        });
        assertThat(alertas.get(0).referenciaId()).isEqualTo(5L);
        assertThat(alertas.get(0).competencia()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(alertas.get(0).mensagem()).contains("Aluguel").contains("10/11/2026").contains("1.800,00");
        assertThat(alertas.get(1).competencia()).isEqualTo(DEZ);
    }

    @Test
    void ordenaPorSeveridadeDepoisCompetenciaDepoisCodigo() {
        projecao(new String[][] {{"500", "500"}, {"-10", "490"}}, new String[] {"500", "-1"});
        when(orcamentoService.situacoes(1L, DEZ)).thenReturn(List.of(
                orcamento(11L, "Lazer", "300", "350", "116.67", SituacaoOrcamento.ESTOURADO)));

        assertThat(service.listar(1L)).extracting(AlertaResponse::codigo).containsExactly(
                CodigoAlerta.ORCAMENTO_ESTOURADO,                    // ALTA, 12/2026
                CodigoAlerta.SALDO_MENSAL_NEGATIVO_PROJETADO,        // ALTA, 01/2027
                CodigoAlerta.RISCO_CENARIO_PESSIMISTA);              // MEDIA
    }

    // ---------- helpers ----------

    /**
     * Série BASE (saldoMes, saldoAcumulado por mês) e acumulado do PESSIMISTA por mês, a partir de 12/2026.
     */
    private void projecao(String[][] base, String[] acumuladoPessimista) {
        List<MesProjetadoResponse> b = new ArrayList<>();
        List<MesProjetadoResponse> p = new ArrayList<>();
        for (int i = 0; i < base.length; i++) {
            b.add(mes(DEZ.plusMonths(i), base[i][0], base[i][1]));
            p.add(mes(DEZ.plusMonths(i), "0", acumuladoPessimista[i]));
        }
        when(projecaoService.projetar(1L, null)).thenReturn(new ProjecaoResponse(null, BigDecimal.ZERO, null,
                Map.of(Cenario.BASE, b, Cenario.PESSIMISTA, p), null));
    }

    private static MesProjetadoResponse mes(YearMonth competencia, String saldoMes, String acumulado) {
        return new MesProjetadoResponse(competencia, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, bd(saldoMes), bd(acumulado), Confiabilidade.ALTA);
    }

    private static SituacaoOrcamentoResponse orcamento(long id, String nome, String limite, String gasto,
                                                       String pct, SituacaoOrcamento situacao) {
        return new SituacaoOrcamentoResponse(id, nome, bd(limite), bd(gasto), bd(pct), situacao);
    }

    private static MetaResponse meta(long id, String nome, SituacaoMeta situacao, YearMonth prevista, LocalDate dataAlvo) {
        MetaProgressoResponse progresso = new MetaProgressoResponse(DEZ, null, BigDecimal.ZERO, BigDecimal.ZERO,
                false, prevista, situacao);
        return new MetaResponse(id, nome, TipoMeta.VALOR_ACUMULADO, null, bd("1000"), dataAlvo, true, progresso);
    }

    private static Lancamento vencido(long id, String descricao, String valor, LocalDate data) {
        Lancamento l = new Lancamento();
        l.setId(id);
        l.setDescricao(descricao);
        l.setValor(bd(valor));
        l.definirData(data);
        return l;
    }

    private static BigDecimal bd(String valor) {
        return new BigDecimal(valor);
    }
}
