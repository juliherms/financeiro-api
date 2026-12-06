package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.ParcelamentoRequest;
import br.com.financas.dto.request.QuitacaoRequest;
import br.com.financas.dto.response.ParcelamentoDetalheResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.LancamentoMapperImpl;
import br.com.financas.mapper.ParcelamentoMapperImpl;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Parcelamento;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.StatusParcelamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.ParcelamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ParcelamentoServiceTest {

    /** "Hoje" = 2026-12-06. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 6);

    @Mock ParcelamentoRepository parcelamentoRepository;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock CategoriaService categoriaService;

    ParcelamentoService service;
    final Usuario usuario = new Usuario();
    Categoria financiamento;
    Categoria salario;

    @BeforeEach
    void setUp() {
        usuario.setId(1L);
        financiamento = categoria(3L, "Financiamento", TipoLancamento.DESPESA, true);
        salario = categoria(20L, "Salário", TipoLancamento.RECEITA, true);
        when(categoriaService.buscar(1L, 3L)).thenReturn(financiamento);
        when(categoriaService.buscar(1L, 20L)).thenReturn(salario);
        when(parcelamentoRepository.save(any(Parcelamento.class))).thenAnswer(i -> {
            Parcelamento p = i.getArgument(0);
            if (p.getId() == null) {
                p.setId(7L);
            }
            return p;
        });
        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(i -> i.getArgument(0));
        service = new ParcelamentoService(parcelamentoRepository, lancamentoRepository, categoriaService,
                new ParcelamentoMapperImpl(), new LancamentoMapperImpl(), CLOCK);
    }

    // ---------- criar ----------

    @Test
    void parcelamentoComecandoNa30De48Gera19Lancamentos() {
        service.criar(1L, request(3L, "Financiamento do carro", "900", 48, 30, LocalDate.of(2026, 12, 15)));

        List<Lancamento> parcelas = capturarParcelas();
        assertThat(parcelas).hasSize(19);
        assertThat(parcelas).extracting(Lancamento::getNumeroParcela)
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(30, 48).boxed().toList());
        assertThat(parcelas.get(0).getDescricao()).isEqualTo("Financiamento do carro (30/48)");
        assertThat(parcelas.get(18).getDescricao()).isEqualTo("Financiamento do carro (48/48)");
        assertThat(parcelas.get(0).getData()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(parcelas.get(18).getData()).isEqualTo(LocalDate.of(2028, 6, 15));
        assertThat(parcelas).allSatisfy(l -> {
            assertThat(l.getStatus()).isEqualTo(StatusLancamento.PREVISTO);
            assertThat(l.getNatureza()).isEqualTo(Natureza.FIXA);
            assertThat(l.getTipo()).isEqualTo(TipoLancamento.DESPESA);
            assertThat(l.getValor()).isEqualByComparingTo("900.00");
            assertThat(l.getParcelamentoId()).isEqualTo(7L);
            assertThat(l.getRecorrenciaId()).isNull();
            assertThat(l.isEditadoManualmente()).isFalse();
            assertThat(l.getCategoria()).isSameAs(financiamento);
        });
    }

    @Test
    void parcelaInicialOmitidaAssume1EGeraTodasAsParcelas() {
        service.criar(1L, request(3L, "Notebook", "500", 3, null, LocalDate.of(2027, 1, 10)));

        assertThat(capturarParcelas()).extracting(Lancamento::getDescricao)
                .containsExactly("Notebook (1/3)", "Notebook (2/3)", "Notebook (3/3)");
    }

    @Test
    void ultimaParcelaIgualAoTotalGeraUmUnicoLancamento() {
        service.criar(1L, request(3L, "Notebook", "500", 12, 12, LocalDate.of(2027, 1, 10)));

        assertThat(capturarParcelas()).singleElement()
                .satisfies(l -> assertThat(l.getDescricao()).isEqualTo("Notebook (12/12)"));
    }

    @Test
    void datasMensaisRespeitamOUltimoDiaDoMesSemDerivar() {
        service.criar(1L, request(3L, "Empréstimo", "100", 4, null, LocalDate.of(2027, 1, 31)));

        assertThat(capturarParcelas()).extracting(Lancamento::getData).containsExactly(
                LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28),
                LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30));
    }

    @Test
    void criarGravaOsDadosDoParcelamentoENormalizaValores() {
        ParcelamentoDetalheResponse r = service.criar(1L,
                new ParcelamentoRequest("  Carro ", 3L, new BigDecimal("900.5"), 48, 30,
                        LocalDate.of(2026, 12, 15), new BigDecimal("38000")));

        assertThat(r.parcelamento().id()).isEqualTo(7L);
        assertThat(r.parcelamento().descricao()).isEqualTo("Carro");
        assertThat(r.parcelamento().valorParcela()).isEqualByComparingTo("900.50");
        assertThat(r.parcelamento().valorContratado()).isEqualByComparingTo("38000.00");
        assertThat(r.parcelamento().parcelaInicial()).isEqualTo(30);
        assertThat(r.parcelamento().status()).isEqualTo(StatusParcelamento.ATIVO);
    }

    @Test
    void criarRejeitaCategoriaDeReceitaCategoriaInativaEParcelaInicialMaiorQueOTotal() {
        assertThatThrownBy(() -> service.criar(1L, request(20L, "X", "10", 5, 1, HOJE)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("TIPO_INCOMPATIVEL");

        financiamento.setAtiva(false);
        assertThatThrownBy(() -> service.criar(1L, request(3L, "X", "10", 5, 1, HOJE)))
                .extracting("codigo").isEqualTo("CATEGORIA_INATIVA");
        financiamento.setAtiva(true);

        assertThatThrownBy(() -> service.criar(1L, request(3L, "X", "10", 5, 6, HOJE)))
                .extracting("codigo").isEqualTo("PARCELA_INICIAL_INVALIDA");

        verify(parcelamentoRepository, never()).save(any());
        verify(lancamentoRepository, never()).saveAll(any());
    }

    @Test
    void criarComCategoriaDeOutroUsuarioPropaga404() {
        when(categoriaService.buscar(1L, 99L)).thenThrow(new RecursoNaoEncontradoException("Categoria não encontrada."));
        assertThatThrownBy(() -> service.criar(1L, request(99L, "X", "10", 5, 1, HOJE)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- detalhe (RF26) ----------

    @Test
    void detalheCalculaPagasRestantesValorPagoSaldoDevedorEUltimaParcela() {
        Parcelamento p = parcelamento(7L, StatusParcelamento.ATIVO);
        when(parcelamentoRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(p));
        when(lancamentoRepository.findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(1L, 7L)).thenReturn(List.of(
                parcela(1, StatusLancamento.REALIZADO, LocalDate.of(2026, 10, 15)),
                parcela(2, StatusLancamento.REALIZADO, LocalDate.of(2026, 11, 15)),
                parcela(3, StatusLancamento.PREVISTO, LocalDate.of(2026, 12, 15)),
                parcela(4, StatusLancamento.PREVISTO, LocalDate.of(2027, 1, 15)),
                parcela(5, StatusLancamento.PREVISTO, LocalDate.of(2027, 2, 15)),
                parcela(6, StatusLancamento.CANCELADO, LocalDate.of(2027, 3, 15))));

        ParcelamentoDetalheResponse d = service.obter(1L, 7L);

        assertThat(d.parcelasPagas()).isEqualTo(2);
        assertThat(d.parcelasRestantes()).isEqualTo(3);
        assertThat(d.valorPago()).isEqualByComparingTo("1800.00");
        assertThat(d.saldoDevedorEstimado()).isEqualByComparingTo("2700.00");
        assertThat(d.dataUltimaParcela()).isEqualTo(LocalDate.of(2027, 3, 15));
        assertThat(d.parcelas()).hasSize(6);
        assertThat(d.lancamentoQuitacao()).isNull();
    }

    @Test
    void detalheDeParcelamentoInexistenteOuDeOutroUsuarioRetorna404() {
        when(parcelamentoRepository.findByIdAndUsuarioId(9L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.obter(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.quitar(1L, 9L, new QuitacaoRequest(null, HOJE)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- quitar (RF25) ----------

    @Test
    void quitarCancelaPrevistasPreservaRealizadasECriaLancamentoDeQuitacao() {
        Parcelamento p = parcelamento(7L, StatusParcelamento.ATIVO);
        when(parcelamentoRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(p));
        Lancamento paga = parcela(1, StatusLancamento.REALIZADO, LocalDate.of(2026, 11, 15));
        Lancamento prevista1 = parcela(2, StatusLancamento.PREVISTO, LocalDate.of(2026, 12, 15));
        Lancamento prevista2 = parcela(3, StatusLancamento.PREVISTO, LocalDate.of(2027, 1, 15));
        when(lancamentoRepository.findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(1L, 7L))
                .thenReturn(List.of(paga, prevista1, prevista2));

        service.quitar(1L, 7L, new QuitacaoRequest(new BigDecimal("1500"), HOJE));

        assertThat(paga.getStatus()).isEqualTo(StatusLancamento.REALIZADO);
        assertThat(prevista1.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        assertThat(prevista2.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        assertThat(p.getStatus()).isEqualTo(StatusParcelamento.QUITADO);

        ArgumentCaptor<Lancamento> captor = ArgumentCaptor.forClass(Lancamento.class);
        verify(lancamentoRepository).save(captor.capture());
        Lancamento quitacao = captor.getValue();
        assertThat(quitacao.getDescricao()).isEqualTo("Financiamento (quitação)");
        assertThat(quitacao.getValor()).isEqualByComparingTo("1500.00");
        assertThat(quitacao.getData()).isEqualTo(HOJE);
        assertThat(quitacao.getStatus()).isEqualTo(StatusLancamento.REALIZADO);
        assertThat(quitacao.getNatureza()).isEqualTo(Natureza.FIXA);
        assertThat(quitacao.getTipo()).isEqualTo(TipoLancamento.DESPESA);
        assertThat(quitacao.getParcelamentoId()).isEqualTo(7L);
        assertThat(quitacao.getNumeroParcela()).isNull();
    }

    @Test
    void quitacaoComDataFuturaFicaPrevista() {
        Parcelamento p = parcelamento(7L, StatusParcelamento.ATIVO);
        when(parcelamentoRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(p));

        service.quitar(1L, 7L, new QuitacaoRequest(new BigDecimal("100"), HOJE.plusDays(1)));

        ArgumentCaptor<Lancamento> captor = ArgumentCaptor.forClass(Lancamento.class);
        verify(lancamentoRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(StatusLancamento.PREVISTO);
    }

    @Test
    void quitarSemValorApenasCancelaAsParcelasPrevistas() {
        Parcelamento p = parcelamento(7L, StatusParcelamento.ATIVO);
        when(parcelamentoRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(p));
        Lancamento prevista = parcela(2, StatusLancamento.PREVISTO, LocalDate.of(2026, 12, 15));
        when(lancamentoRepository.findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(1L, 7L))
                .thenReturn(List.of(prevista));

        ParcelamentoDetalheResponse d = service.quitar(1L, 7L, new QuitacaoRequest(null, HOJE));

        assertThat(prevista.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        assertThat(p.getStatus()).isEqualTo(StatusParcelamento.QUITADO);
        assertThat(d.parcelasRestantes()).isZero();
        assertThat(d.saldoDevedorEstimado()).isEqualByComparingTo("0.00");
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void quitarParcelamentoNaoAtivoLancaRegraDeNegocio() {
        for (StatusParcelamento status : List.of(StatusParcelamento.QUITADO, StatusParcelamento.ENCERRADO)) {
            Parcelamento p = parcelamento(7L, status);
            when(parcelamentoRepository.findByIdAndUsuarioId(7L, 1L)).thenReturn(Optional.of(p));
            assertThatThrownBy(() -> service.quitar(1L, 7L, new QuitacaoRequest(null, HOJE)))
                    .isInstanceOf(RegraNegocioException.class)
                    .extracting("codigo").isEqualTo("PARCELAMENTO_NAO_ATIVO");
        }
    }

    @Test
    void listarMapeiaOsParcelamentosDoUsuario() {
        when(parcelamentoRepository.findByUsuarioIdOrderByIdDesc(1L))
                .thenReturn(List.of(parcelamento(7L, StatusParcelamento.ATIVO)));

        assertThat(service.listar(1L)).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo(7L);
            assertThat(r.categoriaNome()).isEqualTo("Financiamento");
        });
    }

    // ---------- helpers ----------

    private ParcelamentoRequest request(Long categoriaId, String descricao, String valor, int total,
                                        Integer inicial, LocalDate primeira) {
        return new ParcelamentoRequest(descricao, categoriaId, new BigDecimal(valor), total, inicial, primeira, null);
    }

    @SuppressWarnings("unchecked")
    private List<Lancamento> capturarParcelas() {
        ArgumentCaptor<List<Lancamento>> captor = ArgumentCaptor.forClass((Class<List<Lancamento>>) (Class<?>) List.class);
        verify(lancamentoRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    private Categoria categoria(Long id, String nome, TipoLancamento tipo, boolean ativa) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setUsuario(usuario);
        c.setNome(nome);
        c.setTipo(tipo);
        c.setNaturezaPadrao(Natureza.FIXA);
        c.setAtiva(ativa);
        return c;
    }

    private Parcelamento parcelamento(Long id, StatusParcelamento status) {
        Parcelamento p = new Parcelamento();
        p.setId(id);
        p.setUsuario(usuario);
        p.setCategoria(financiamento);
        p.setDescricao("Financiamento");
        p.setValorParcela(new BigDecimal("900.00"));
        p.setTotalParcelas(6);
        p.setParcelaInicial(1);
        p.setDataPrimeiraParcela(LocalDate.of(2026, 10, 15));
        p.setStatus(status);
        return p;
    }

    private Lancamento parcela(int numero, StatusLancamento status, LocalDate data) {
        Lancamento l = new Lancamento();
        l.setId((long) numero);
        l.setUsuario(usuario);
        l.setCategoria(financiamento);
        l.setTipo(TipoLancamento.DESPESA);
        l.setNatureza(Natureza.FIXA);
        l.setDescricao("Financiamento (" + numero + "/6)");
        l.setValor(new BigDecimal("900.00"));
        l.definirData(data);
        l.setStatus(status);
        l.setParcelamentoId(7L);
        l.setNumeroParcela(numero);
        return l;
    }
}
