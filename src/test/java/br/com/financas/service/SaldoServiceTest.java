package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.repository.TotalPorTipo;
import br.com.financas.service.SaldoService.MovimentoMensal;
import br.com.financas.service.SaldoService.SaldoMensal;
import java.math.BigDecimal;
import java.time.YearMonth;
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
class SaldoServiceTest {

    private static final YearMonth JAN = YearMonth.of(2025, 1);
    private static final YearMonth FEV = YearMonth.of(2025, 2);
    private static final YearMonth MAR = YearMonth.of(2025, 3);

    @Mock LancamentoRepository lancamentoRepository;
    @Mock ConfiguracaoFinanceiraRepository configuracaoRepository;

    SaldoService service;
    ConfiguracaoFinanceira config;

    @BeforeEach
    void setUp() {
        config = new ConfiguracaoFinanceira();
        config.setSaldoInicial(new BigDecimal("1500.00"));
        config.setCompetenciaSaldoInicial(JAN);
        when(configuracaoRepository.findByUsuarioId(1L)).thenReturn(Optional.of(config));
        service = new SaldoService(lancamentoRepository, configuracaoRepository);
    }

    // ---------- movimento por mês ----------

    @Test
    void movimentoSeparaPorNaturezaEStatusEPreencheMesesSemLancamentos() {
        when(lancamentoRepository.somarPorCompetencia(1L, JAN, FEV)).thenReturn(List.of(
                linha(JAN, TipoLancamento.RECEITA, Natureza.FIXA, StatusLancamento.REALIZADO, "6000"),
                linha(JAN, TipoLancamento.RECEITA, Natureza.VARIAVEL, StatusLancamento.PREVISTO, "500"),
                linha(JAN, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.REALIZADO, "1800"),
                linha(JAN, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.PREVISTO, "120"),
                linha(JAN, TipoLancamento.DESPESA, Natureza.VARIAVEL, StatusLancamento.REALIZADO, "700")));

        Map<YearMonth, MovimentoMensal> mov = service.movimentoPorMes(1L, JAN, FEV);

        assertThat(mov).containsOnlyKeys(JAN, FEV);
        MovimentoMensal jan = mov.get(JAN);
        assertThat(jan.receitas().total()).isEqualByComparingTo("6500");
        assertThat(jan.receitas().fixas()).isEqualByComparingTo("6000");
        assertThat(jan.receitas().variaveis()).isEqualByComparingTo("500");
        assertThat(jan.receitas().realizado()).isEqualByComparingTo("6000");
        assertThat(jan.receitas().previsto()).isEqualByComparingTo("500");
        assertThat(jan.despesas().total()).isEqualByComparingTo("2620");
        assertThat(jan.despesas().fixas()).isEqualByComparingTo("1920");
        assertThat(jan.despesas().variaveis()).isEqualByComparingTo("700");
        assertThat(jan.despesas().realizado()).isEqualByComparingTo("2500");
        assertThat(jan.despesas().previsto()).isEqualByComparingTo("120");
        assertThat(jan.saldoMes()).isEqualByComparingTo("3880");
        assertThat(jan.saldoMesRealizado()).isEqualByComparingTo("3500");

        MovimentoMensal fev = mov.get(FEV);
        assertThat(fev.receitas().total()).isEqualByComparingTo("0");
        assertThat(fev.despesas().total()).isEqualByComparingTo("0");
        assertThat(fev.saldoMes()).isEqualByComparingTo("0");
        assertThat(fev.receitas().total().scale()).isEqualTo(2);
    }

    @Test
    void totalIgualSomaDeFixasEVariaveisEDeRealizadoEPrevisto() {
        when(lancamentoRepository.somarPorCompetencia(1L, JAN, JAN)).thenReturn(List.of(
                linha(JAN, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.REALIZADO, "100.50"),
                linha(JAN, TipoLancamento.DESPESA, Natureza.VARIAVEL, StatusLancamento.PREVISTO, "49.50")));

        SaldoService.Totais d = service.movimentoPorMes(1L, JAN, JAN).get(JAN).despesas();

        assertThat(d.total()).isEqualByComparingTo("150.00");
        assertThat(d.realizado().add(d.previsto())).isEqualByComparingTo(d.total());
    }

    // ---------- saldo acumulado ----------

    @Test
    void saldoAcumuladoSomaSaldoInicialEOLiquidoDesdeACompetenciaInicial() {
        when(lancamentoRepository.somarPorTipo(1L, JAN, MAR)).thenReturn(List.of(
                new TotalPorTipo(TipoLancamento.RECEITA, new BigDecimal("7000.00")),
                new TotalPorTipo(TipoLancamento.DESPESA, new BigDecimal("3000.00"))));

        assertThat(service.saldoAcumulado(1L, MAR)).isEqualByComparingTo("5500.00");
    }

    @Test
    void saldoAcumuladoPodeSerNegativoComSaldoInicialNegativo() {
        config.setSaldoInicial(new BigDecimal("-1000.00"));
        when(lancamentoRepository.somarPorTipo(1L, JAN, JAN)).thenReturn(List.of(
                new TotalPorTipo(TipoLancamento.DESPESA, new BigDecimal("300.00"))));

        assertThat(service.saldoAcumulado(1L, JAN)).isEqualByComparingTo("-1300.00");
    }

    @Test
    void semMovimentoOAcumuladoEOSaldoInicial() {
        when(lancamentoRepository.somarPorTipo(1L, JAN, MAR)).thenReturn(List.of());

        assertThat(service.saldoAcumulado(1L, MAR)).isEqualByComparingTo("1500.00");
    }

    @Test
    void antesDaCompetenciaInicialOAcumuladoESoOSaldoInicialSemConsultarLancamentos() {
        assertThat(service.saldoAcumulado(1L, YearMonth.of(2024, 12))).isEqualByComparingTo("1500.00");

        verify(lancamentoRepository, never()).somarPorTipo(any(), any(), any());
    }

    @Test
    void configuracaoInexistenteRetorna404() {
        when(configuracaoRepository.findByUsuarioId(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.saldoAcumulado(9L, JAN)).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.serie(9L, JAN, FEV)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- série ----------

    @Test
    void serieAcumulaMesAMesAPartirDoSaldoInicial() {
        when(lancamentoRepository.somarPorCompetencia(1L, JAN, MAR)).thenReturn(List.of(
                linha(JAN, TipoLancamento.RECEITA, Natureza.FIXA, StatusLancamento.REALIZADO, "6000"),
                linha(JAN, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.REALIZADO, "2620"),
                linha(FEV, TipoLancamento.RECEITA, Natureza.VARIAVEL, StatusLancamento.REALIZADO, "500"),
                linha(FEV, TipoLancamento.DESPESA, Natureza.VARIAVEL, StatusLancamento.REALIZADO, "300")));

        List<SaldoMensal> serie = service.serie(1L, JAN, MAR);

        assertThat(serie).extracting(s -> s.movimento().competencia()).containsExactly(JAN, FEV, MAR);
        assertThat(serie).extracting(s -> s.movimento().saldoMes())
                .usingElementComparator(java.util.Comparator.<BigDecimal>naturalOrder())
                .containsExactly(new BigDecimal("3380"), new BigDecimal("200"), BigDecimal.ZERO);
        assertThat(serie).extracting(SaldoMensal::saldoAcumulado)
                .usingElementComparator(java.util.Comparator.<BigDecimal>naturalOrder())
                .containsExactly(new BigDecimal("4880"), new BigDecimal("5080"), new BigDecimal("5080"));
        verify(lancamentoRepository, never()).somarPorTipo(any(), any(), any());
    }

    @Test
    void serieComecandoAntesDaCompetenciaInicialMantemOSaldoInicialAteElaEIgnoraMesesAnteriores() {
        config.setSaldoInicial(new BigDecimal("-1000.00"));
        config.setCompetenciaSaldoInicial(FEV);
        when(lancamentoRepository.somarPorCompetencia(1L, JAN, MAR)).thenReturn(List.of(
                linha(JAN, TipoLancamento.RECEITA, Natureza.FIXA, StatusLancamento.REALIZADO, "9999"),
                linha(FEV, TipoLancamento.RECEITA, Natureza.FIXA, StatusLancamento.REALIZADO, "800"),
                linha(MAR, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.PREVISTO, "100")));

        List<SaldoMensal> serie = service.serie(1L, JAN, MAR);

        assertThat(serie).extracting(SaldoMensal::saldoAcumulado)
                .usingElementComparator(java.util.Comparator.<BigDecimal>naturalOrder())
                .containsExactly(new BigDecimal("-1000"), new BigDecimal("-200"), new BigDecimal("-300"));
    }

    @Test
    void serieComecandoDepoisDaCompetenciaInicialPartedoAcumuladoDoMesAnterior() {
        when(lancamentoRepository.somarPorTipo(1L, JAN, FEV)).thenReturn(List.of(
                new TotalPorTipo(TipoLancamento.RECEITA, new BigDecimal("1000.00")),
                new TotalPorTipo(TipoLancamento.DESPESA, new BigDecimal("400.00"))));
        when(lancamentoRepository.somarPorCompetencia(1L, MAR, MAR)).thenReturn(List.of(
                linha(MAR, TipoLancamento.RECEITA, Natureza.FIXA, StatusLancamento.REALIZADO, "50")));

        List<SaldoMensal> serie = service.serie(1L, MAR, MAR);

        assertThat(serie).singleElement()
                .satisfies(s -> assertThat(s.saldoAcumulado()).isEqualByComparingTo("2150.00"));
    }

    @Test
    void serieIniciadaNaPropriaCompetenciaInicialComecaDoSaldoInicial() {
        when(lancamentoRepository.somarPorCompetencia(1L, JAN, JAN)).thenReturn(List.of(
                linha(JAN, TipoLancamento.DESPESA, Natureza.FIXA, StatusLancamento.REALIZADO, "500")));

        List<SaldoMensal> serie = service.serie(1L, JAN, JAN);

        assertThat(serie).singleElement()
                .satisfies(s -> assertThat(s.saldoAcumulado()).isEqualByComparingTo("1000.00"));
        verify(lancamentoRepository, never()).somarPorTipo(any(), any(), any());
    }

    // ---------- helpers ----------

    private static TotalPorCompetencia linha(YearMonth competencia, TipoLancamento tipo, Natureza natureza,
                                             StatusLancamento status, String total) {
        return new TotalPorCompetencia(competencia, tipo, natureza, status, new BigDecimal(total));
    }
}
