package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.RecorrenciaRequest;
import br.com.financas.dto.response.RecorrenciaResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.RecorrenciaMapperImpl;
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
class RecorrenciaServiceTest {

    /** "Hoje" = 2026-12-06 (mês atual 2026-12). */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final YearMonth ATUAL = YearMonth.of(2026, 12);

    @Mock RecorrenciaRepository recorrenciaRepository;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock CategoriaService categoriaService;
    @Mock MaterializacaoRecorrenciaService materializacao;

    RecorrenciaService service;
    final Usuario usuario = new Usuario();
    Categoria academia;
    Categoria energia;

    @BeforeEach
    void setUp() {
        usuario.setId(1L);
        academia = categoria(10L, "Academia", Natureza.FIXA, true);
        energia = categoria(11L, "Energia", Natureza.VARIAVEL, true);
        when(categoriaService.buscar(1L, 10L)).thenReturn(academia);
        when(categoriaService.buscar(1L, 11L)).thenReturn(energia);
        when(recorrenciaRepository.save(any(Recorrencia.class))).thenAnswer(i -> {
            Recorrencia r = i.getArgument(0);
            if (r.getId() == null) {
                r.setId(5L);
            }
            return r;
        });
        service = new RecorrenciaService(recorrenciaRepository, lancamentoRepository, categoriaService,
                materializacao, new RecorrenciaMapperImpl(), CLOCK);
    }

    // ---------- criar ----------

    @Test
    void criarAssumeNaturezaDaCategoriaEAtivaPorPadraoEMaterializa() {
        RecorrenciaResponse r = service.criar(1L, request(10L, "  Academia  ", "120", 10, ATUAL, null, null, null));

        assertThat(r.id()).isEqualTo(5L);
        assertThat(r.descricao()).isEqualTo("Academia");
        assertThat(r.natureza()).isEqualTo(Natureza.FIXA);
        assertThat(r.ativa()).isTrue();
        assertThat(r.valor()).isEqualByComparingTo("120.00");
        assertThat(r.categoriaNome()).isEqualTo("Academia");
        verify(materializacao).gerarCorrenteESeguinte(any(Recorrencia.class));
    }

    @Test
    void criarComNaturezaEAtivaInformadas() {
        RecorrenciaResponse r = service.criar(1L,
                request(11L, "Luz", "200", 5, ATUAL, ATUAL.plusMonths(6), Natureza.FIXA, false));

        assertThat(r.natureza()).isEqualTo(Natureza.FIXA);
        assertThat(r.ativa()).isFalse();
        assertThat(r.competenciaFim()).isEqualTo(ATUAL.plusMonths(6));
    }

    @Test
    void criarRejeitaCategoriaInativaEPeriodoInvalido() {
        academia.setAtiva(false);
        assertThatThrownBy(() -> service.criar(1L, request(10L, "A", "10", 1, ATUAL, null, null, null)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("CATEGORIA_INATIVA");

        assertThatThrownBy(() -> service.criar(1L, request(11L, "A", "10", 1, ATUAL, ATUAL.minusMonths(1), null, null)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("PERIODO_INVALIDO");
        verify(recorrenciaRepository, never()).save(any());
        verify(materializacao, never()).gerarCorrenteESeguinte(any());
    }

    @Test
    void criarComCategoriaDeOutroUsuarioPropaga404() {
        when(categoriaService.buscar(1L, 99L)).thenThrow(new RecursoNaoEncontradoException("Categoria não encontrada."));
        assertThatThrownBy(() -> service.criar(1L, request(99L, "A", "10", 1, ATUAL, null, null, null)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- atualizar (RF21) ----------

    @Test
    void atualizarPropagaAosPrevistosFuturosNaoEditadosEPreservaOsEditados() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        Lancamento normal = lancamento(1L, YearMonth.of(2026, 12), StatusLancamento.PREVISTO, false);
        Lancamento editado = lancamento(2L, YearMonth.of(2027, 1), StatusLancamento.PREVISTO, true);
        editado.setValor(new BigDecimal("999.00"));
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.PREVISTO, ATUAL)).thenReturn(List.of(normal, editado));

        service.atualizar(1L, 5L, request(11L, "Academia Plus", "150", 20, YearMonth.of(2026, 1), null,
                Natureza.VARIAVEL, null));

        assertThat(normal.getValor()).isEqualByComparingTo("150.00");
        assertThat(normal.getDescricao()).isEqualTo("Academia Plus");
        assertThat(normal.getData()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(normal.getNatureza()).isEqualTo(Natureza.VARIAVEL);
        assertThat(normal.getCategoria()).isSameAs(energia);
        assertThat(normal.getStatus()).isEqualTo(StatusLancamento.PREVISTO);
        // lançamento editado manualmente permanece intacto
        assertThat(editado.getValor()).isEqualByComparingTo("999.00");
        assertThat(editado.getDescricao()).isEqualTo("Academia mensal");
        assertThat(editado.getData()).isEqualTo(LocalDate.of(2027, 1, 10));
        verify(materializacao).gerarCorrenteESeguinte(r);
    }

    @Test
    void atualizarNuncaConsultaLancamentosRealizados() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));

        service.atualizar(1L, 5L, request(10L, "Academia", "130", 10, YearMonth.of(2026, 1), null, null, null));

        verify(lancamentoRepository, never()).findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                anyLong(), anyLong(), eq(StatusLancamento.REALIZADO), any());
        verify(lancamentoRepository, never()).findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                anyLong(), anyLong(), eq(StatusLancamento.CANCELADO), any());
    }

    @Test
    void atualizarCancelaPrevistosQueSaemDoPeriodo() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        Lancamento dentro = lancamento(1L, YearMonth.of(2026, 12), StatusLancamento.PREVISTO, false);
        Lancamento fora = lancamento(2L, YearMonth.of(2027, 2), StatusLancamento.PREVISTO, false);
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.PREVISTO, ATUAL)).thenReturn(List.of(dentro, fora));

        service.atualizar(1L, 5L, request(10L, "Academia", "120", 10, YearMonth.of(2026, 1),
                YearMonth.of(2027, 1), null, null));

        assertThat(dentro.getStatus()).isEqualTo(StatusLancamento.PREVISTO);
        assertThat(fora.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
    }

    @Test
    void desativarViaPutCancelaTodosOsPrevistosFuturosInclusiveEditados() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        Lancamento normal = lancamento(1L, YearMonth.of(2026, 12), StatusLancamento.PREVISTO, false);
        Lancamento editado = lancamento(2L, YearMonth.of(2027, 1), StatusLancamento.PREVISTO, true);
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.PREVISTO, ATUAL)).thenReturn(List.of(normal, editado));

        RecorrenciaResponse resposta = service.atualizar(1L, 5L,
                request(10L, "Academia", "120", 10, YearMonth.of(2026, 1), null, null, false));

        assertThat(resposta.ativa()).isFalse();
        assertThat(normal.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        assertThat(editado.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        verify(materializacao, never()).gerarCorrenteESeguinte(any());
    }

    @Test
    void reativarRestauraCanceladosFuturosNaoEditadosEMaterializa() {
        Recorrencia r = recorrencia(5L, academia);
        r.setAtiva(false);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        Lancamento cancelado = lancamento(1L, YearMonth.of(2026, 12), StatusLancamento.CANCELADO, false);
        Lancamento canceladoEditado = lancamento(2L, YearMonth.of(2027, 1), StatusLancamento.CANCELADO, true);
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.CANCELADO, ATUAL)).thenReturn(List.of(cancelado, canceladoEditado));
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.PREVISTO, ATUAL)).thenReturn(List.of(cancelado));

        RecorrenciaResponse resposta = service.atualizar(1L, 5L,
                request(10L, "Academia", "120", 10, YearMonth.of(2026, 1), null, null, true));

        assertThat(resposta.ativa()).isTrue();
        assertThat(cancelado.getStatus()).isEqualTo(StatusLancamento.PREVISTO);
        assertThat(canceladoEditado.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        verify(materializacao).gerarCorrenteESeguinte(r);
    }

    @Test
    void atualizarTrocaDeCategoriaExigeCategoriaAtivaMasMesmaCategoriaInativaEPermitida() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));

        academia.setAtiva(false);
        assertThat(service.atualizar(1L, 5L,
                request(10L, "Academia", "130", 10, YearMonth.of(2026, 1), null, null, null)).valor())
                .isEqualByComparingTo("130");

        energia.setAtiva(false);
        assertThatThrownBy(() -> service.atualizar(1L, 5L,
                request(11L, "Academia", "130", 10, YearMonth.of(2026, 1), null, null, null)))
                .extracting("codigo").isEqualTo("CATEGORIA_INATIVA");
    }

    @Test
    void atualizarComPeriodoInvalidoELancamentoDeOutroUsuario() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.atualizar(1L, 5L,
                request(10L, "A", "10", 10, ATUAL, ATUAL.minusMonths(2), null, null)))
                .extracting("codigo").isEqualTo("PERIODO_INVALIDO");

        when(recorrenciaRepository.findByIdAndUsuarioId(9L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.atualizar(1L, 9L, request(10L, "A", "10", 10, ATUAL, null, null, null)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- encerrar (RF22) ----------

    @Test
    void encerrarDesativaECancelaPrevistosFuturos() {
        Recorrencia r = recorrencia(5L, academia);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));
        Lancamento l1 = lancamento(1L, YearMonth.of(2026, 12), StatusLancamento.PREVISTO, false);
        Lancamento l2 = lancamento(2L, YearMonth.of(2027, 1), StatusLancamento.PREVISTO, true);
        when(lancamentoRepository.findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
                1L, 5L, StatusLancamento.PREVISTO, ATUAL)).thenReturn(List.of(l1, l2));

        service.encerrar(1L, 5L);

        assertThat(r.isAtiva()).isFalse();
        assertThat(l1.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        assertThat(l2.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        verify(recorrenciaRepository).save(r);
    }

    @Test
    void encerrarEIdempotenteENaoSalvaDeNovoQuandoJaInativa() {
        Recorrencia r = recorrencia(5L, academia);
        r.setAtiva(false);
        when(recorrenciaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(r));

        service.encerrar(1L, 5L);

        verify(recorrenciaRepository, never()).save(any());
    }

    @Test
    void encerrarRecorrenciaInexistenteRetorna404() {
        when(recorrenciaRepository.findByIdAndUsuarioId(9L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.encerrar(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.obter(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- consulta ----------

    @Test
    void listarUsaOFiltroDeAtivaQuandoInformado() {
        when(recorrenciaRepository.findByUsuarioIdOrderByDescricaoAscIdAsc(1L))
                .thenReturn(List.of(recorrencia(1L, academia), recorrencia(2L, academia)));
        when(recorrenciaRepository.findByUsuarioIdAndAtivaOrderByDescricaoAscIdAsc(1L, false))
                .thenReturn(List.of(recorrencia(3L, academia)));

        assertThat(service.listar(1L, null)).hasSize(2);
        assertThat(service.listar(1L, false)).singleElement().satisfies(r -> assertThat(r.id()).isEqualTo(3L));
    }

    // ---------- helpers ----------

    private RecorrenciaRequest request(Long categoriaId, String descricao, String valor, int dia,
                                       YearMonth inicio, YearMonth fim, Natureza natureza, Boolean ativa) {
        return new RecorrenciaRequest(descricao, categoriaId, natureza, new BigDecimal(valor), dia, inicio, fim, ativa);
    }

    private Categoria categoria(Long id, String nome, Natureza natureza, boolean ativa) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setUsuario(usuario);
        c.setNome(nome);
        c.setTipo(TipoLancamento.DESPESA);
        c.setNaturezaPadrao(natureza);
        c.setAtiva(ativa);
        return c;
    }

    private Recorrencia recorrencia(Long id, Categoria categoria) {
        Recorrencia r = new Recorrencia();
        r.setId(id);
        r.setUsuario(usuario);
        r.setCategoria(categoria);
        r.setNatureza(Natureza.FIXA);
        r.setDescricao("Academia mensal");
        r.setValor(new BigDecimal("120.00"));
        r.setDiaVencimento(10);
        r.setCompetenciaInicio(YearMonth.of(2026, 1));
        r.setAtiva(true);
        return r;
    }

    private Lancamento lancamento(Long id, YearMonth competencia, StatusLancamento status, boolean editado) {
        Lancamento l = new Lancamento();
        l.setId(id);
        l.setUsuario(usuario);
        l.setCategoria(academia);
        l.setTipo(TipoLancamento.DESPESA);
        l.setNatureza(Natureza.FIXA);
        l.setDescricao("Academia mensal");
        l.setValor(new BigDecimal("120.00"));
        l.definirData(competencia.atDay(10));
        l.setStatus(status);
        l.setRecorrenciaId(5L);
        l.setEditadoManualmente(editado);
        return l;
    }
}
