package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.MetaRequest;
import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.MetaMapperImpl;
import br.com.financas.model.entity.Meta;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.Confiabilidade;
import br.com.financas.model.enums.SituacaoMeta;
import br.com.financas.model.enums.TipoMeta;
import br.com.financas.repository.MetaRepository;
import br.com.financas.repository.UsuarioRepository;
import br.com.financas.service.SaldoService.MovimentoMensal;
import br.com.financas.service.SaldoService.Totais;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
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
class MetaServiceTest {

    /** "Hoje" = 2026-12-06. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth DEZ = YearMonth.of(2026, 12);

    @Mock MetaRepository metaRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock ProjecaoService projecaoService;
    @Mock SaldoService saldoService;

    MetaService service;

    @BeforeEach
    void setUp() {
        when(usuarioRepository.getReferenceById(1L)).thenReturn(new Usuario());
        when(metaRepository.save(any(Meta.class))).thenAnswer(i -> {
            Meta m = i.getArgument(0);
            m.setId(7L);
            return m;
        });
        service = new MetaService(metaRepository, usuarioRepository, projecaoService, saldoService,
                new MetaMapperImpl(), CLOCK);
    }

    // ---------- CRUD ----------

    @Test
    void criaMetaDeTaxaGuardandoSoOPercentual() {
        movimento("0", "0");
        MetaResponse r = service.criar(1L, new MetaRequest("Poupar 20%", TipoMeta.TAXA_POUPANCA,
                new BigDecimal("20"), new BigDecimal("999"), LocalDate.of(2027, 1, 1), null));

        assertThat(r.id()).isEqualTo(7L);
        assertThat(r.percentualAlvo()).isEqualByComparingTo("20.00");
        assertThat(r.valorAlvo()).isNull();
        assertThat(r.dataAlvo()).isNull();
        assertThat(r.ativa()).isTrue();
    }

    @Test
    void criaMetaDeValorGuardandoValorEData() {
        movimento("0", "0");
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("2500.00"));
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("2500", "5000", "10000"));

        MetaResponse r = service.criar(1L, new MetaRequest("  Viagem  ", TipoMeta.VALOR_ACUMULADO,
                new BigDecimal("20"), new BigDecimal("10000"), LocalDate.of(2027, 2, 1), null));

        assertThat(r.nome()).isEqualTo("Viagem");
        assertThat(r.percentualAlvo()).isNull();
        assertThat(r.valorAlvo()).isEqualByComparingTo("10000.00");
        assertThat(r.dataAlvo()).isEqualTo(LocalDate.of(2027, 2, 1));
    }

    @Test
    void camposObrigatoriosPorTipo() {
        assertThatThrownBy(() -> service.criar(1L, new MetaRequest("A", TipoMeta.TAXA_POUPANCA, null,
                BigDecimal.TEN, null, null)))
                .isInstanceOf(RegraNegocioException.class).extracting("codigo").isEqualTo("PERCENTUAL_ALVO_OBRIGATORIO");
        assertThatThrownBy(() -> service.criar(1L, new MetaRequest("A", TipoMeta.VALOR_ACUMULADO, BigDecimal.TEN,
                null, null, null)))
                .isInstanceOf(RegraNegocioException.class).extracting("codigo").isEqualTo("VALOR_ALVO_OBRIGATORIO");
        verify(metaRepository, never()).save(any());
    }

    @Test
    void atualizarTrocaDeTipoLimpaOsCamposDoTipoAnteriorEPreservaAtivaQuandoOmitida() {
        Meta m = meta(7L, TipoMeta.TAXA_POUPANCA, "20", null, null, false);
        when(metaRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(m));
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(BigDecimal.ZERO);

        service.atualizar(1L, 7L, new MetaRequest("Reserva", TipoMeta.VALOR_ACUMULADO, null,
                new BigDecimal("5000"), null, null));

        assertThat(m.getTipo()).isEqualTo(TipoMeta.VALOR_ACUMULADO);
        assertThat(m.getPercentualAlvo()).isNull();
        assertThat(m.getValorAlvo()).isEqualByComparingTo("5000.00");
        assertThat(m.isAtiva()).isFalse();
    }

    @Test
    void metaInexistenteOuDeOutroUsuarioRetorna404() {
        when(metaRepository.findByIdAndUsuarioId(9L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.atualizar(1L, 9L, new MetaRequest("A", TipoMeta.TAXA_POUPANCA,
                BigDecimal.TEN, null, null, null))).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.remover(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void removeMetaDoUsuario() {
        Meta m = meta(7L, TipoMeta.TAXA_POUPANCA, "20", null, null, true);
        when(metaRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(m));

        service.remover(1L, 7L);

        verify(metaRepository).delete(m);
    }

    // ---------- progresso: taxa de poupança ----------

    @Test
    void taxaDePoupancaCompararaTaxaRealDoMesComOAlvo() {
        // Receitas 5000, despesas 4000 → taxa 20%.
        movimento("5000", "4000");
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.TAXA_POUPANCA, "20", null, null, true),
                meta(2L, TipoMeta.TAXA_POUPANCA, "40", null, null, true)));

        List<MetaResponse> r = service.listar(1L);

        assertThat(r.get(0).progresso().taxaAtual()).isEqualByComparingTo("20.00");
        assertThat(r.get(0).progresso().atingida()).isTrue();
        assertThat(r.get(0).progresso().percentualAtingido()).isEqualByComparingTo("100.00");
        assertThat(r.get(0).progresso().competencia()).isEqualTo(DEZ);
        assertThat(r.get(1).progresso().atingida()).isFalse();
        assertThat(r.get(1).progresso().percentualAtingido()).isEqualByComparingTo("50.00");
        assertThat(r.get(1).progresso().situacao()).isNull();
        verifyNoInteractions(projecaoService);
    }

    @Test
    void taxaSemReceitaNoMesFicaNulaENaoAtingida() {
        movimento("0", "300");
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.TAXA_POUPANCA, "20", null, null, true)));

        MetaResponse r = service.listar(1L).get(0);

        assertThat(r.progresso().taxaAtual()).isNull();
        assertThat(r.progresso().percentualAtingido()).isNull();
        assertThat(r.progresso().atingida()).isFalse();
    }

    // ---------- progresso: valor acumulado ----------

    @Test
    void dataPrevistaEOPrimeiroMesDoBaseComAcumuladoNoAlvoENoPrazoSemDataAlvo() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("2500.00"));
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("3000", "6000", "9000", "12000"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "9000", null, true)));

        MetaResponse r = service.listar(1L).get(0);

        assertThat(r.progresso().saldoAtual()).isEqualByComparingTo("2500.00");
        assertThat(r.progresso().percentualAtingido()).isEqualByComparingTo("27.78");
        assertThat(r.progresso().competenciaPrevista()).isEqualTo(DEZ.plusMonths(2));
        assertThat(r.progresso().situacao()).isEqualTo(SituacaoMeta.NO_PRAZO);
        assertThat(r.progresso().atingida()).isFalse();
    }

    @Test
    void atrasadaQuandoPrevistaDepoisDaDataAlvoENoPrazoQuandoNoMesmoMesOuAntes() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("1000.00"));
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("3000", "6000", "9000"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "9000", LocalDate.of(2027, 1, 31), true),   // prevista 2027-02
                meta(2L, TipoMeta.VALOR_ACUMULADO, null, "9000", LocalDate.of(2027, 2, 1), true),    // mesmo mês
                meta(3L, TipoMeta.VALOR_ACUMULADO, null, "9000", LocalDate.of(2027, 6, 1), true)));

        List<MetaResponse> r = service.listar(1L);

        assertThat(r.get(0).progresso().situacao()).isEqualTo(SituacaoMeta.ATRASADA);
        assertThat(r.get(1).progresso().situacao()).isEqualTo(SituacaoMeta.NO_PRAZO);
        assertThat(r.get(2).progresso().situacao()).isEqualTo(SituacaoMeta.NO_PRAZO);
    }

    @Test
    void inatingivelNoHorizonteQuandoNenhumMesAtingeOAlvo() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("100.00"));
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("200", "300"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "10000", LocalDate.of(2030, 1, 1), true)));

        MetaResponse r = service.listar(1L).get(0);

        assertThat(r.progresso().competenciaPrevista()).isNull();
        assertThat(r.progresso().situacao()).isEqualTo(SituacaoMeta.INATINGIVEL_NO_HORIZONTE);
    }

    @Test
    void metaJaAtingidaTemComoPrevistaOMesCorrenteSemProjetar() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("12000.00"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "10000", LocalDate.of(2026, 12, 31), true)));

        MetaResponse r = service.listar(1L).get(0);

        assertThat(r.progresso().atingida()).isTrue();
        assertThat(r.progresso().competenciaPrevista()).isEqualTo(DEZ);
        assertThat(r.progresso().situacao()).isEqualTo(SituacaoMeta.NO_PRAZO);
        assertThat(r.progresso().percentualAtingido()).isEqualByComparingTo("120.00");
        verifyNoInteractions(projecaoService);
    }

    @Test
    void saldoNegativoGeraPercentualNegativo() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(new BigDecimal("-500.00"));
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("-400"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "1000", null, true)));

        assertThat(service.listar(1L).get(0).progresso().percentualAtingido()).isEqualByComparingTo("-50.00");
    }

    // ---------- inativas e reaproveitamento da projeção ----------

    @Test
    void metaInativaNaoTemProgressoENaoConsultaNada() {
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "1000", null, false)));

        assertThat(service.listar(1L).get(0).progresso()).isNull();
        verifyNoInteractions(projecaoService, saldoService);
    }

    @Test
    void projecaoInformadaEReaproveitadaESoCalculadaUmaVezParaVariasMetas() {
        when(saldoService.saldoAcumulado(1L, DEZ)).thenReturn(BigDecimal.ZERO);
        when(projecaoService.projetar(1L, null)).thenReturn(projecao("100", "200"));
        when(metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(1L)).thenReturn(List.of(
                meta(1L, TipoMeta.VALOR_ACUMULADO, null, "100", null, true),
                meta(2L, TipoMeta.VALOR_ACUMULADO, null, "200", null, true)));

        service.listar(1L);
        verify(projecaoService).projetar(1L, null); // uma única chamada para as duas metas

        ProjecaoResponse pronta = projecao("100", "200");
        service.listar(1L, pronta);
        verify(projecaoService).projetar(1L, null); // continua uma só: a segunda listagem usou a informada
    }

    // ---------- helpers ----------

    private void movimento(String receitas, String despesas) {
        Totais r = new Totais(new BigDecimal(receitas), BigDecimal.ZERO, new BigDecimal(receitas), BigDecimal.ZERO);
        Totais d = new Totais(BigDecimal.ZERO, new BigDecimal(despesas), new BigDecimal(despesas), BigDecimal.ZERO);
        when(saldoService.movimentoPorMes(1L, DEZ, DEZ)).thenReturn(Map.of(DEZ, new MovimentoMensal(DEZ, r, d)));
    }

    /** Série BASE a partir do mês corrente com os saldos acumulados informados. */
    private static ProjecaoResponse projecao(String... acumulados) {
        List<MesProjetadoResponse> base = new ArrayList<>();
        for (int i = 0; i < acumulados.length; i++) {
            BigDecimal acumulado = new BigDecimal(acumulados[i]);
            base.add(new MesProjetadoResponse(DEZ.plusMonths(i), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, acumulado, Confiabilidade.ALTA));
        }
        return new ProjecaoResponse(null, BigDecimal.ZERO, null, Map.of(Cenario.BASE, base), null);
    }

    private static Meta meta(long id, TipoMeta tipo, String percentual, String valor, LocalDate dataAlvo, boolean ativa) {
        Meta m = new Meta();
        m.setId(id);
        m.setNome("Meta " + id);
        m.setTipo(tipo);
        m.setPercentualAlvo(percentual == null ? null : new BigDecimal(percentual).setScale(2));
        m.setValorAlvo(valor == null ? null : new BigDecimal(valor).setScale(2));
        m.setDataAlvo(dataAlvo);
        m.setAtiva(ativa);
        return m;
    }
}
