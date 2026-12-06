package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MaterializacaoRecorrenciaServiceTest {

    /** "Hoje" = 2026-12-06; mês atual 2026-12, seguinte 2027-01. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth ATUAL = YearMonth.of(2026, 12);
    private static final YearMonth SEGUINTE = YearMonth.of(2027, 1);

    @Mock RecorrenciaRepository recorrenciaRepository;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock PlatformTransactionManager transactionManager;

    MaterializacaoRecorrenciaService service;
    final Usuario usuario = new Usuario();
    Categoria categoria;

    @BeforeEach
    void setUp() {
        usuario.setId(1L);
        categoria = new Categoria();
        categoria.setId(10L);
        categoria.setUsuario(usuario);
        categoria.setNome("Academia");
        categoria.setTipo(TipoLancamento.DESPESA);
        categoria.setNaturezaPadrao(Natureza.FIXA);
        categoria.setAtiva(true);
        service = new MaterializacaoRecorrenciaService(recorrenciaRepository, lancamentoRepository, CLOCK,
                transactionManager);
        when(lancamentoRepository.findRecorrenciaIdsComLancamento(anyLong(), any(), anyCollection()))
                .thenReturn(List.of());
        when(lancamentoRepository.saveAllAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    // ---------- materializar ----------

    @Test
    void geraLancamentoPrevistoComOsDadosDaRegra() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));

        int criados = service.materializar(1L, ATUAL);

        assertThat(criados).isEqualTo(1);
        Lancamento l = capturarCriados().get(0);
        assertThat(l.getRecorrenciaId()).isEqualTo(5L);
        assertThat(l.getStatus()).isEqualTo(StatusLancamento.PREVISTO);
        assertThat(l.getTipo()).isEqualTo(TipoLancamento.DESPESA);
        assertThat(l.getNatureza()).isEqualTo(Natureza.FIXA);
        assertThat(l.getDescricao()).isEqualTo("Academia mensal");
        assertThat(l.getValor()).isEqualByComparingTo("120.00");
        assertThat(l.getData()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(l.getCompetencia()).isEqualTo(ATUAL);
        assertThat(l.getCategoria()).isSameAs(categoria);
        assertThat(l.getUsuario()).isSameAs(usuario);
        assertThat(l.isEditadoManualmente()).isFalse();
        assertThat(l.getNumeroParcela()).isNull();
    }

    @Test
    void diaInexistenteNoMesUsaOUltimoDiaDoMes() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 31)));

        service.materializar(1L, YearMonth.of(2027, 2));
        service.materializar(1L, YearMonth.of(2028, 2)); // ano bissexto
        service.materializar(1L, YearMonth.of(2027, 4));
        service.materializar(1L, YearMonth.of(2027, 3));

        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository, times(4)).saveAllAndFlush(captor.capture());
        assertThat(captor.getAllValues()).extracting(l -> l.get(0).getData()).containsExactly(
                LocalDate.of(2027, 2, 28), LocalDate.of(2028, 2, 29),
                LocalDate.of(2027, 4, 30), LocalDate.of(2027, 3, 31));
    }

    @Test
    void ignoraRecorrenciasForaDoPeriodoInativasOuComCategoriaInativa() {
        Recorrencia antesDoInicio = recorrencia(1L, 10);
        antesDoInicio.setCompetenciaInicio(YearMonth.of(2027, 1));
        Recorrencia depoisDoFim = recorrencia(2L, 10);
        depoisDoFim.setCompetenciaFim(YearMonth.of(2026, 11));
        Recorrencia inativa = recorrencia(3L, 10);
        inativa.setAtiva(false);
        Categoria categoriaInativa = new Categoria();
        categoriaInativa.setId(11L);
        categoriaInativa.setAtiva(false);
        categoriaInativa.setTipo(TipoLancamento.DESPESA);
        Recorrencia comCategoriaInativa = recorrencia(4L, 10);
        comCategoriaInativa.setCategoria(categoriaInativa);
        Recorrencia valida = recorrencia(6L, 10);
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L))
                .thenReturn(List.of(antesDoInicio, depoisDoFim, inativa, comCategoriaInativa, valida));

        int criados = service.materializar(1L, ATUAL);

        assertThat(criados).isEqualTo(1);
        assertThat(capturarCriados()).singleElement().satisfies(l -> assertThat(l.getRecorrenciaId()).isEqualTo(6L));
    }

    @Test
    void ePeriodoInclusivoNosDoisExtremos() {
        Recorrencia r = recorrencia(5L, 10);
        r.setCompetenciaInicio(ATUAL);
        r.setCompetenciaFim(ATUAL);
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(r));

        assertThat(service.materializar(1L, ATUAL)).isEqualTo(1);
        assertThat(service.materializar(1L, SEGUINTE)).isZero();
        assertThat(service.materializar(1L, YearMonth.of(2026, 11))).isZero();
    }

    @Test
    void eIdempotenteNaoRecriaLancamentoJaExistente() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L))
                .thenReturn(List.of(recorrencia(5L, 10), recorrencia(6L, 15)));
        when(lancamentoRepository.findRecorrenciaIdsComLancamento(eq(1L), eq(ATUAL), anyCollection()))
                .thenReturn(List.of(5L));

        int criados = service.materializar(1L, ATUAL);

        assertThat(criados).isEqualTo(1);
        assertThat(capturarCriados()).singleElement().satisfies(l -> assertThat(l.getRecorrenciaId()).isEqualTo(6L));
    }

    @Test
    void rodarDuasVezesNaoDuplica() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));
        when(lancamentoRepository.findRecorrenciaIdsComLancamento(eq(1L), eq(ATUAL), anyCollection()))
                .thenReturn(List.of(), List.of(5L));

        assertThat(service.materializar(1L, ATUAL)).isEqualTo(1);
        assertThat(service.materializar(1L, ATUAL)).isZero();
    }

    @Test
    void semRecorrenciasVigentesNaoConsultaLancamentos() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of());

        assertThat(service.materializar(1L, ATUAL)).isZero();
        verifyNoInteractions(lancamentoRepository);
    }

    // ---------- garantir (sob demanda) ----------

    @Test
    void garantirCompetenciaAposOMesSeguinteNaoFazNada() {
        service.garantir(1L, YearMonth.of(2027, 2));

        verifyNoInteractions(recorrenciaRepository, lancamentoRepository, transactionManager);
    }

    @Test
    void garantirSemCompetenciaMaterializaMesAtualESeguinteEmTransacoesProprias() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));

        service.garantir(1L, null);

        verify(transactionManager, times(2)).getTransaction(any());
        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository, times(2)).saveAllAndFlush(captor.capture());
        assertThat(captor.getAllValues()).extracting(l -> l.get(0).getCompetencia())
                .containsExactly(ATUAL, SEGUINTE);
    }

    @Test
    void garantirCompetenciaPassadaMaterializaApenasEla() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));

        service.garantir(1L, YearMonth.of(2026, 3));

        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository).saveAllAndFlush(captor.capture());
        assertThat(captor.getValue()).singleElement()
                .satisfies(l -> assertThat(l.getCompetencia()).isEqualTo(YearMonth.of(2026, 3)));
    }

    @Test
    void corridaComOutraExecucaoERepetidaUmaVezESemPropagarErro() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));
        when(lancamentoRepository.saveAllAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("uk_lancamento_recorrencia_competencia"))
                .thenAnswer(i -> i.getArgument(0));

        service.garantir(1L, ATUAL);

        verify(lancamentoRepository, times(2)).saveAllAndFlush(any());
        verify(transactionManager).rollback(any());
    }

    @Test
    void corridaPersistenteDesisteSilenciosamenteAposAsTentativas() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));
        when(lancamentoRepository.saveAllAndFlush(any())).thenThrow(new DataIntegrityViolationException("x"));

        service.garantir(1L, ATUAL);

        verify(lancamentoRepository, times(2)).saveAllAndFlush(any());
    }

    @Test
    void garantirPeriodoMaterializaCadaMesAteOLimiteDeMesAtualMaisUm() {
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenReturn(List.of(recorrencia(5L, 10)));

        service.garantirPeriodo(1L, YearMonth.of(2026, 10), YearMonth.of(2027, 6));

        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository, times(4)).saveAllAndFlush(captor.capture());
        assertThat(captor.getAllValues()).extracting(l -> l.get(0).getCompetencia()).containsExactly(
                YearMonth.of(2026, 10), YearMonth.of(2026, 11), ATUAL, SEGUINTE);
    }

    @Test
    void garantirPeriodoTotalmenteNoFuturoDistanteNaoFazNada() {
        service.garantirPeriodo(1L, YearMonth.of(2027, 3), YearMonth.of(2027, 8));

        verifyNoInteractions(recorrenciaRepository, lancamentoRepository, transactionManager);
    }

    // ---------- job diário ----------

    @Test
    void materializarTodosProcessaCadaUsuarioNoMesAtualESeguinte() {
        when(recorrenciaRepository.findUsuarioIdsComRecorrenciaAtiva()).thenReturn(List.of(1L, 2L));
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(anyLong())).thenReturn(List.of());

        service.materializarTodos();

        verify(recorrenciaRepository, times(2)).findByUsuarioIdAndAtivaTrue(1L);
        verify(recorrenciaRepository, times(2)).findByUsuarioIdAndAtivaTrue(2L);
    }

    @Test
    void falhaEmUmUsuarioNaoImpedeOsDemais() {
        when(recorrenciaRepository.findUsuarioIdsComRecorrenciaAtiva()).thenReturn(List.of(1L, 2L));
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(1L)).thenThrow(new IllegalStateException("falha"));
        when(recorrenciaRepository.findByUsuarioIdAndAtivaTrue(2L)).thenReturn(List.of(recorrencia(7L, 5)));

        service.materializarTodos();

        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository, times(2)).saveAllAndFlush(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(l -> assertThat(l.get(0).getRecorrenciaId()).isEqualTo(7L));
    }

    // ---------- geração imediata na criação/alteração da regra ----------

    @Test
    void gerarCorrenteESeguinteCriaOsDoisMesesQuandoAusentes() {
        Recorrencia r = recorrencia(5L, 10);

        service.gerarCorrenteESeguinte(r);

        ArgumentCaptor<Lancamento> captor = ArgumentCaptor.forClass(Lancamento.class);
        verify(lancamentoRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(Lancamento::getCompetencia).containsExactly(ATUAL, SEGUINTE);
    }

    @Test
    void gerarCorrenteESeguintePulaOQueJaExisteEOQueEstaForaDoPeriodo() {
        Recorrencia r = recorrencia(5L, 10);
        r.setCompetenciaFim(ATUAL);
        when(lancamentoRepository.existsByRecorrenciaIdAndCompetencia(5L, ATUAL)).thenReturn(true);

        service.gerarCorrenteESeguinte(r);

        verify(lancamentoRepository, never()).save(any());
    }

    // ---------- helpers ----------

    private Recorrencia recorrencia(Long id, int dia) {
        Recorrencia r = new Recorrencia();
        r.setId(id);
        r.setUsuario(usuario);
        r.setCategoria(categoria);
        r.setNatureza(Natureza.FIXA);
        r.setDescricao("Academia mensal");
        r.setValor(new BigDecimal("120.00"));
        r.setDiaVencimento(dia);
        r.setCompetenciaInicio(YearMonth.of(2026, 1));
        r.setAtiva(true);
        return r;
    }

    private List<Lancamento> capturarCriados() {
        ArgumentCaptor<List<Lancamento>> captor = listaCaptor();
        verify(lancamentoRepository).saveAllAndFlush(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<List<Lancamento>> listaCaptor() {
        return ArgumentCaptor.forClass((Class<List<Lancamento>>) (Class<?>) List.class);
    }
}
