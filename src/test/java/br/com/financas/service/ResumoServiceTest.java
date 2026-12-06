package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.response.CategoriaResumoResponse;
import br.com.financas.dto.response.ResumoMensalResponse;
import br.com.financas.dto.response.SerieMensalResponse;
import br.com.financas.dto.response.SituacaoOrcamentoResponse;
import br.com.financas.model.enums.SituacaoOrcamento;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCategoria;
import br.com.financas.service.SaldoService.MovimentoMensal;
import br.com.financas.service.SaldoService.SaldoMensal;
import br.com.financas.service.SaldoService.Totais;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ResumoServiceTest {

    private static final YearMonth DEZ = YearMonth.of(2026, 12);

    @Mock SaldoService saldoService;
    @Mock MaterializacaoRecorrenciaService materializacao;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock OrcamentoService orcamentoService;

    ResumoService service;

    @BeforeEach
    void setUp() {
        service = new ResumoService(saldoService, materializacao, lancamentoRepository, orcamentoService);
    }

    // ---------- resumo mensal ----------

    @Test
    void resumoMontaTotaisSaldosECategoriasDoExemploDoPrd() {
        // receitas 6500 (6000 fixas + 500 variáveis; 6000 realizado + 500 previsto)
        // despesas 4870 (2820 fixas + 2050 variáveis; 3100 realizado + 1770 previsto)
        MovimentoMensal mov = new MovimentoMensal(DEZ,
                totais("6000", "500", "6000", "500"), totais("2820", "2050", "3100", "1770"));
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, mov));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("3130.00"));
        when(lancamentoRepository.somarPorCategoria(1L, DEZ)).thenReturn(List.of(
                new TotalPorCategoria(1L, "Aluguel", TipoLancamento.DESPESA, Natureza.FIXA, new BigDecimal("1800.00"))));

        ResumoMensalResponse r = service.obter(1L, DEZ);

        assertThat(r.competencia()).isEqualTo(DEZ);
        assertThat(r.receitas().total()).isEqualByComparingTo("6500.00");
        assertThat(r.receitas().fixas()).isEqualByComparingTo("6000.00");
        assertThat(r.receitas().variaveis()).isEqualByComparingTo("500.00");
        assertThat(r.receitas().realizado()).isEqualByComparingTo("6000.00");
        assertThat(r.receitas().previsto()).isEqualByComparingTo("500.00");
        assertThat(r.despesas().total()).isEqualByComparingTo("4870.00");
        assertThat(r.despesas().fixas()).isEqualByComparingTo("2820.00");
        assertThat(r.despesas().variaveis()).isEqualByComparingTo("2050.00");
        assertThat(r.despesas().realizado()).isEqualByComparingTo("3100.00");
        assertThat(r.despesas().previsto()).isEqualByComparingTo("1770.00");
        assertThat(r.saldoMes()).isEqualByComparingTo("1630.00");
        assertThat(r.saldoMesRealizado()).isEqualByComparingTo("2900.00");
        assertThat(r.saldoAcumulado()).isEqualByComparingTo("3130.00");
        assertThat(r.porCategoria()).singleElement().satisfies(c -> {
            assertThat(c.nome()).isEqualTo("Aluguel");
            assertThat(c.valor()).isEqualByComparingTo("1800.00");
            assertThat(c.percentualDespesas()).isEqualByComparingTo("36.96"); // 1800 / 4870
        });
        assertThat(r.orcamentos()).isEmpty();
    }

    @Test
    void resumoIncluiSituacaoDosOrcamentosComOsTotaisJaCarregados() {
        MovimentoMensal mov = new MovimentoMensal(DEZ, totais("0", "0", "0", "0"), totais("1800", "0", "1800", "0"));
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, mov));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(BigDecimal.ZERO);
        List<TotalPorCategoria> totais = List.of(
                new TotalPorCategoria(1L, "Aluguel", TipoLancamento.DESPESA, Natureza.FIXA, new BigDecimal("1800.00")));
        when(lancamentoRepository.somarPorCategoria(1L, DEZ)).thenReturn(totais);
        SituacaoOrcamentoResponse situacao = new SituacaoOrcamentoResponse(1L, "Aluguel", new BigDecimal("2000.00"),
                new BigDecimal("1800.00"), new BigDecimal("90.00"), SituacaoOrcamento.ATENCAO);
        when(orcamentoService.situacoes(1L, DEZ, totais)).thenReturn(List.of(situacao));

        assertThat(service.obter(1L, DEZ).orcamentos()).containsExactly(situacao);
    }

    @Test
    void resumoGaranteAMaterializacaoDasRecorrenciasAntesDeAgregar() {
        MovimentoMensal vazio = new MovimentoMensal(DEZ, totais("0", "0", "0", "0"), totais("0", "0", "0", "0"));
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, vazio));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(BigDecimal.ZERO);

        service.obter(1L, DEZ);

        InOrder ordem = inOrder(materializacao, saldoService);
        ordem.verify(materializacao).garantir(1L, DEZ);
        ordem.verify(saldoService).movimentoPorMes(1L, DEZ, DEZ);
    }

    @Test
    void categoriasOrdenamDespesasPrimeiroPorValorDecrescenteEReceitasNaoTemPercentual() {
        MovimentoMensal mov = new MovimentoMensal(DEZ, totais("5000", "0", "5000", "0"), totais("1000", "0", "1000", "0"));
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, mov));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(BigDecimal.ZERO);
        when(lancamentoRepository.somarPorCategoria(1L, DEZ)).thenReturn(List.of(
                cat(20L, "Salário", TipoLancamento.RECEITA, "5000"),
                cat(1L, "Energia", TipoLancamento.DESPESA, "250"),
                cat(2L, "Aluguel", TipoLancamento.DESPESA, "750")));

        List<CategoriaResumoResponse> porCategoria = service.obter(1L, DEZ).porCategoria();

        assertThat(porCategoria).extracting(CategoriaResumoResponse::nome)
                .containsExactly("Aluguel", "Energia", "Salário");
        assertThat(porCategoria.get(0).percentualDespesas()).isEqualByComparingTo("75.00");
        assertThat(porCategoria.get(1).percentualDespesas()).isEqualByComparingTo("25.00");
        assertThat(porCategoria.get(2).percentualDespesas()).isNull();
    }

    @Test
    void mesSemLancamentosRetornaZerosENenhumaCategoria() {
        MovimentoMensal vazio = new MovimentoMensal(DEZ, totais("0", "0", "0", "0"), totais("0", "0", "0", "0"));
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, vazio));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("1500.00"));

        ResumoMensalResponse r = service.obter(1L, DEZ);

        assertThat(r.saldoMes()).isEqualByComparingTo("0");
        assertThat(r.saldoMesRealizado()).isEqualByComparingTo("0");
        assertThat(r.saldoAcumulado()).isEqualByComparingTo("1500.00");
        assertThat(r.porCategoria()).isEmpty();
    }

    // ---------- série ----------

    @Test
    void serieMapeiaOsMesesEGaranteAMaterializacaoDoPeriodo() {
        YearMonth jan = YearMonth.of(2026, 1);
        YearMonth fev = YearMonth.of(2026, 2);
        when(saldoService.serie(1L, jan, fev)).thenReturn(List.of(
                new SaldoMensal(new MovimentoMensal(jan, totais("6000", "0", "6000", "0"),
                        totais("2000", "0", "2000", "0")), new BigDecimal("5500.00")),
                new SaldoMensal(new MovimentoMensal(fev, totais("6000", "0", "6000", "0"),
                        totais("1000", "500", "1500", "0")), new BigDecimal("10000.00"))));

        List<SerieMensalResponse> serie = service.serie(1L, jan, fev);

        verify(materializacao).garantirPeriodo(1L, jan, fev);
        assertThat(serie).hasSize(2);
        assertThat(serie.get(0).competencia()).isEqualTo(jan);
        assertThat(serie.get(0).receitas()).isEqualByComparingTo("6000");
        assertThat(serie.get(0).despesas()).isEqualByComparingTo("2000");
        assertThat(serie.get(0).saldoMes()).isEqualByComparingTo("4000");
        assertThat(serie.get(0).saldoAcumulado()).isEqualByComparingTo("5500");
        assertThat(serie.get(1).despesas()).isEqualByComparingTo("1500");
        assertThat(serie.get(1).saldoMes()).isEqualByComparingTo("4500");
        assertThat(serie.get(1).saldoAcumulado()).isEqualByComparingTo("10000");
    }

    @Test
    void serieAceitaExatamente36MesesERejeita37() {
        YearMonth de = YearMonth.of(2024, 1);
        when(saldoService.serie(1L, de, de.plusMonths(35))).thenReturn(List.of());

        assertThat(service.serie(1L, de, de.plusMonths(35))).isEmpty();

        assertThatThrownBy(() -> service.serie(1L, de, de.plusMonths(36)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("INTERVALO_MUITO_LONGO");
    }

    @Test
    void serieRejeitaFimAnteriorAoInicioSemEfeitosColaterais() {
        assertThatThrownBy(() -> service.serie(1L, DEZ, DEZ.minusMonths(1)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("INTERVALO_INVALIDO");

        verify(materializacao, never()).garantirPeriodo(any(), any(), any());
        verify(saldoService, never()).serie(any(), any(), any());
    }

    @Test
    void serieDeUmUnicoMesEValida() {
        when(saldoService.serie(1L, DEZ, DEZ)).thenReturn(List.of());

        assertThat(service.serie(1L, DEZ, DEZ)).isEmpty();
        verify(materializacao).garantirPeriodo(1L, DEZ, DEZ);
    }

    // ---------- helpers ----------

    private static Totais totais(String fixas, String variaveis, String realizado, String previsto) {
        return new Totais(new BigDecimal(fixas), new BigDecimal(variaveis),
                new BigDecimal(realizado), new BigDecimal(previsto));
    }

    private static TotalPorCategoria cat(Long id, String nome, TipoLancamento tipo, String total) {
        return new TotalPorCategoria(id, nome, tipo, Natureza.FIXA, new BigDecimal(total));
    }
}
