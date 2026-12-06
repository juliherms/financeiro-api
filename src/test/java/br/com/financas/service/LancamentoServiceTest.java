package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.EfetivarRequest;
import br.com.financas.dto.request.LancamentoFiltro;
import br.com.financas.dto.request.LancamentoRequest;
import br.com.financas.dto.response.LancamentoResponse;
import br.com.financas.dto.response.PaginaResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.LancamentoMapperImpl;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LancamentoServiceTest {

    /** "Hoje" = 2026-12-06 (08:00 em São Paulo). */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 6);

    @Mock LancamentoRepository lancamentoRepository;
    @Mock CategoriaService categoriaService;
    @Mock MaterializacaoRecorrenciaService materializacao;

    LancamentoService service;
    final Usuario usuario = new Usuario();
    Categoria alimentacao;
    Categoria salario;

    @BeforeEach
    void setUp() {
        usuario.setId(1L);
        alimentacao = categoria(10L, "Alimentação", TipoLancamento.DESPESA, Natureza.VARIAVEL, true);
        salario = categoria(20L, "Salário", TipoLancamento.RECEITA, Natureza.FIXA, true);
        when(categoriaService.buscar(1L, 10L)).thenReturn(alimentacao);
        when(categoriaService.buscar(1L, 20L)).thenReturn(salario);
        when(lancamentoRepository.save(any(Lancamento.class))).thenAnswer(i -> i.getArgument(0));
        service = new LancamentoService(lancamentoRepository, categoriaService, materializacao,
                new LancamentoMapperImpl(), CLOCK);
    }

    // ---------- criação ----------

    @Test
    void criarHerdaTipoENaturezaDaCategoriaECalculaCompetencia() {
        LancamentoResponse r = service.criar(1L, request(10L, "150.5", HOJE.minusDays(3), null, null));

        assertThat(r.tipo()).isEqualTo(TipoLancamento.DESPESA);
        assertThat(r.natureza()).isEqualTo(Natureza.VARIAVEL);
        assertThat(r.competencia()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(r.valor()).isEqualByComparingTo("150.50").extracting(BigDecimal::scale).isEqualTo(2);
        assertThat(r.categoriaId()).isEqualTo(10L);
        assertThat(r.categoriaNome()).isEqualTo("Alimentação");
        assertThat(r.editadoManualmente()).isFalse();
        assertThat(r.criadoEm()).isEqualTo(java.time.LocalDateTime.of(2026, 12, 6, 8, 0));
    }

    @Test
    void criarReceitaHerdaTipoReceita() {
        LancamentoResponse r = service.criar(1L, request(20L, "6000", HOJE, null, null));
        assertThat(r.tipo()).isEqualTo(TipoLancamento.RECEITA);
        assertThat(r.natureza()).isEqualTo(Natureza.FIXA);
    }

    @Test
    void criarComNaturezaInformadaSobrescrevePadraoDaCategoria() {
        LancamentoResponse r = service.criar(1L, request(10L, "10", HOJE, Natureza.FIXA, null));
        assertThat(r.natureza()).isEqualTo(Natureza.FIXA);
    }

    @Test
    void statusPadraoDependeDaDataEmRelacaoAHoje() {
        assertThat(service.criar(1L, request(10L, "10", HOJE.minusDays(1), null, null)).status())
                .isEqualTo(StatusLancamento.REALIZADO);
        assertThat(service.criar(1L, request(10L, "10", HOJE, null, null)).status())
                .isEqualTo(StatusLancamento.REALIZADO);
        assertThat(service.criar(1L, request(10L, "10", HOJE.plusDays(1), null, null)).status())
                .isEqualTo(StatusLancamento.PREVISTO);
    }

    @Test
    void statusInformadoPrevaleceSobreOPadrao() {
        assertThat(service.criar(1L, request(10L, "10", HOJE.minusDays(5), null, StatusLancamento.PREVISTO)).status())
                .isEqualTo(StatusLancamento.PREVISTO);
    }

    @Test
    void criarComStatusCanceladoELancamentoEmCategoriaInativaSaoRejeitados() {
        assertThatThrownBy(() -> service.criar(1L, request(10L, "10", HOJE, null, StatusLancamento.CANCELADO)))
                .isInstanceOf(RegraNegocioException.class)
                .extracting("codigo").isEqualTo("STATUS_INVALIDO");

        alimentacao.setAtiva(false);
        assertThatThrownBy(() -> service.criar(1L, request(10L, "10", HOJE, null, null)))
                .isInstanceOf(RegraNegocioException.class)
                .hasMessageContaining("Alimentação")
                .extracting("codigo").isEqualTo("CATEGORIA_INATIVA");
        verify(lancamentoRepository, never()).save(any());
    }

    @Test
    void criarComCategoriaInexistenteOuDeOutroUsuarioPropaga404() {
        when(categoriaService.buscar(1L, 99L)).thenThrow(new RecursoNaoEncontradoException("Categoria não encontrada."));
        assertThatThrownBy(() -> service.criar(1L, request(99L, "10", HOJE, null, null)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- atualização ----------

    @Test
    void atualizarRecalculaCompetenciaEMantemStatusENaturezaQuandoOmitidos() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, YearMonth.of(2026, 12).atDay(20));
        l.setNatureza(Natureza.FIXA);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.atualizar(1L, 1L, request(10L, "99.99", LocalDate.of(2027, 2, 3), null, null));

        assertThat(r.competencia()).isEqualTo(YearMonth.of(2027, 2));
        assertThat(r.status()).isEqualTo(StatusLancamento.PREVISTO);
        assertThat(r.natureza()).isEqualTo(Natureza.FIXA);
        assertThat(r.valor()).isEqualByComparingTo("99.99");
        assertThat(r.editadoManualmente()).isFalse();
    }

    @Test
    void atualizarLancamentoGeradoMarcaEditadoManualmente() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE.plusDays(10));
        l.setRecorrenciaId(5L);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.atualizar(1L, 1L, request(10L, "245.90", HOJE.plusDays(10), null, null));

        assertThat(r.editadoManualmente()).isTrue();
        assertThat(r.recorrenciaId()).isEqualTo(5L);
    }

    @Test
    void atualizarTrocaDeCategoriaAtualizaTipoEExigeCategoriaAtiva() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.atualizar(1L, 1L, request(20L, "10", HOJE, null, null));
        assertThat(r.tipo()).isEqualTo(TipoLancamento.RECEITA);
        assertThat(r.categoriaId()).isEqualTo(20L);

        salario.setAtiva(false);
        Lancamento outro = lancamento(2L, StatusLancamento.PREVISTO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(2L, 1L)).thenReturn(Optional.of(outro));
        assertThatThrownBy(() -> service.atualizar(1L, 2L, request(20L, "10", HOJE, null, null)))
                .extracting("codigo").isEqualTo("CATEGORIA_INATIVA");
    }

    @Test
    void atualizarMantendoCategoriaInativaECategoriaAtualEPermitido() {
        alimentacao.setAtiva(false);
        Lancamento l = lancamento(1L, StatusLancamento.REALIZADO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.atualizar(1L, 1L, request(10L, "55", HOJE, null, null));

        assertThat(r.valor()).isEqualByComparingTo("55");
    }

    @Test
    void atualizarCanceladoOuParaStatusCanceladoELancamentoInexistenteFalham() {
        Lancamento cancelado = lancamento(1L, StatusLancamento.CANCELADO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(cancelado));
        assertThatThrownBy(() -> service.atualizar(1L, 1L, request(10L, "10", HOJE, null, null)))
                .extracting("codigo").isEqualTo("LANCAMENTO_CANCELADO");

        Lancamento ativo = lancamento(2L, StatusLancamento.PREVISTO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(2L, 1L)).thenReturn(Optional.of(ativo));
        assertThatThrownBy(() -> service.atualizar(1L, 2L,
                request(10L, "10", HOJE, null, StatusLancamento.CANCELADO)))
                .extracting("codigo").isEqualTo("STATUS_INVALIDO");

        when(lancamentoRepository.findByIdAndUsuarioId(3L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.atualizar(1L, 3L, request(10L, "10", HOJE, null, null)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- efetivar ----------

    @Test
    void efetivarSemAjustesMarcaRealizadoSemAlterarValorEData() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE.plusDays(4));
        l.setRecorrenciaId(5L);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.efetivar(1L, 1L, null);

        assertThat(r.status()).isEqualTo(StatusLancamento.REALIZADO);
        assertThat(r.valor()).isEqualByComparingTo("100");
        assertThat(r.data()).isEqualTo(HOJE.plusDays(4));
        assertThat(r.editadoManualmente()).isFalse();
    }

    @Test
    void efetivarComAjustesAtualizaValorDataECompetencia() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, LocalDate.of(2026, 12, 31));
        l.setParcelamentoId(8L);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.efetivar(1L, 1L,
                new EfetivarRequest(new BigDecimal("123.45"), LocalDate.of(2027, 1, 2)));

        assertThat(r.status()).isEqualTo(StatusLancamento.REALIZADO);
        assertThat(r.valor()).isEqualByComparingTo("123.45");
        assertThat(r.data()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(r.competencia()).isEqualTo(YearMonth.of(2027, 1));
        assertThat(r.editadoManualmente()).isTrue();
    }

    @Test
    void efetivarAjusteIgualAoOriginalNaoMarcaEditado() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE);
        l.setRecorrenciaId(5L);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        LancamentoResponse r = service.efetivar(1L, 1L, new EfetivarRequest(new BigDecimal("100.00"), HOJE));

        assertThat(r.editadoManualmente()).isFalse();
    }

    @Test
    void efetivarLancamentoAvulsoComAjusteNaoMarcaEditadoManualmente() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        assertThat(service.efetivar(1L, 1L, new EfetivarRequest(new BigDecimal("1"), null)).editadoManualmente())
                .isFalse();
    }

    @Test
    void efetivarSoEPermitidoParaPrevisto() {
        for (StatusLancamento status : List.of(StatusLancamento.REALIZADO, StatusLancamento.CANCELADO)) {
            Lancamento l = lancamento(1L, status, HOJE);
            when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));
            assertThatThrownBy(() -> service.efetivar(1L, 1L, null))
                    .isInstanceOf(RegraNegocioException.class)
                    .extracting("codigo").isEqualTo("STATUS_INVALIDO");
        }
    }

    // ---------- cancelar / excluir ----------

    @Test
    void cancelarMudaStatusEEIdempotente() {
        Lancamento l = lancamento(1L, StatusLancamento.REALIZADO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(l));

        service.cancelar(1L, 1L);
        assertThat(l.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
        service.cancelar(1L, 1L);
        assertThat(l.getStatus()).isEqualTo(StatusLancamento.CANCELADO);
    }

    @Test
    void excluirAvulsoRemoveELancamentoGeradoELancaRegraDeNegocio() {
        Lancamento avulso = lancamento(1L, StatusLancamento.PREVISTO, HOJE);
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(avulso));
        service.excluir(1L, 1L);
        verify(lancamentoRepository).delete(avulso);

        Lancamento deRecorrencia = lancamento(2L, StatusLancamento.PREVISTO, HOJE);
        deRecorrencia.setRecorrenciaId(3L);
        Lancamento deParcelamento = lancamento(3L, StatusLancamento.PREVISTO, HOJE);
        deParcelamento.setParcelamentoId(4L);
        when(lancamentoRepository.findByIdAndUsuarioId(2L, 1L)).thenReturn(Optional.of(deRecorrencia));
        when(lancamentoRepository.findByIdAndUsuarioId(3L, 1L)).thenReturn(Optional.of(deParcelamento));

        for (long id : new long[]{2L, 3L}) {
            assertThatThrownBy(() -> service.excluir(1L, id))
                    .isInstanceOf(RegraNegocioException.class)
                    .extracting("codigo").isEqualTo("LANCAMENTO_GERADO");
        }
        verify(lancamentoRepository, never()).delete(deRecorrencia);
        verify(lancamentoRepository, never()).delete(deParcelamento);
    }

    // ---------- consulta ----------

    @Test
    void obterDeOutroUsuarioRetorna404() {
        when(lancamentoRepository.findByIdAndUsuarioId(1L, 2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.obter(2L, 1L)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarOrdenaPorDataDescEConvertePagina() {
        Lancamento l = lancamento(1L, StatusLancamento.PREVISTO, HOJE);
        Page<Lancamento> page = new PageImpl<>(List.of(l), PageRequest.of(1, 5), 6);
        when(lancamentoRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        PaginaResponse<LancamentoResponse> r = service.listar(1L,
                new LancamentoFiltro(null, null, null, null, null), 1, 5);

        verify(materializacao).garantir(1L, null);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(lancamentoRepository).findAll(any(Specification.class), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(captor.getValue().getPageSize()).isEqualTo(5);
        assertThat(captor.getValue().getSort().getOrderFor("data").isDescending()).isTrue();
        assertThat(r.conteudo()).hasSize(1);
        assertThat(r.totalElementos()).isEqualTo(6);
        assertThat(r.totalPaginas()).isEqualTo(2);
        assertThat(r.pagina()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarComCompetenciaGaranteMaterializacaoDaCompetenciaConsultada() {
        when(lancamentoRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.listar(1L, new LancamentoFiltro(YearMonth.of(2026, 11), null, null, null, null), 0, 20);

        verify(materializacao).garantir(1L, YearMonth.of(2026, 11));
    }

    // ---------- helpers ----------

    private LancamentoRequest request(Long categoriaId, String valor, LocalDate data, Natureza natureza,
                                      StatusLancamento status) {
        return new LancamentoRequest("  Descrição  ", new BigDecimal(valor), data, categoriaId, natureza, status, null);
    }

    private Categoria categoria(Long id, String nome, TipoLancamento tipo, Natureza natureza, boolean ativa) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setUsuario(usuario);
        c.setNome(nome);
        c.setTipo(tipo);
        c.setNaturezaPadrao(natureza);
        c.setAtiva(ativa);
        return c;
    }

    private Lancamento lancamento(Long id, StatusLancamento status, LocalDate data) {
        Lancamento l = new Lancamento();
        l.setId(id);
        l.setUsuario(usuario);
        l.setCategoria(alimentacao);
        l.setTipo(TipoLancamento.DESPESA);
        l.setNatureza(Natureza.VARIAVEL);
        l.setDescricao("Mercado");
        l.setValor(new BigDecimal("100.00"));
        l.definirData(data);
        l.setStatus(status);
        return l;
    }
}
