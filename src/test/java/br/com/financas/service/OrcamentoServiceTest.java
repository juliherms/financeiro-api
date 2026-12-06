package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.OrcamentoRequest;
import br.com.financas.dto.response.OrcamentoResponse;
import br.com.financas.dto.response.SituacaoOrcamentoResponse;
import br.com.financas.exception.ConflitoException;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.OrcamentoMapperImpl;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.entity.Orcamento;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.SituacaoOrcamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.OrcamentoRepository;
import br.com.financas.repository.TotalPorCategoria;
import java.math.BigDecimal;
import java.time.YearMonth;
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
class OrcamentoServiceTest {

    private static final YearMonth DEZ = YearMonth.of(2026, 12);

    @Mock OrcamentoRepository orcamentoRepository;
    @Mock CategoriaService categoriaService;
    @Mock LancamentoRepository lancamentoRepository;
    @Mock ConfiguracaoFinanceiraRepository configuracaoRepository;

    OrcamentoService service;
    final Usuario usuario = new Usuario();
    ConfiguracaoFinanceira config;

    @BeforeEach
    void setUp() {
        config = new ConfiguracaoFinanceira();
        config.setAlertaOrcamentoPct(new BigDecimal("80.00"));
        when(configuracaoRepository.findByUsuarioId(1L)).thenReturn(Optional.of(config));
        when(orcamentoRepository.save(any(Orcamento.class))).thenAnswer(i -> {
            Orcamento o = i.getArgument(0);
            o.setId(50L);
            return o;
        });
        service = new OrcamentoService(orcamentoRepository, categoriaService, lancamentoRepository,
                configuracaoRepository, new OrcamentoMapperImpl());
    }

    // ---------- CRUD ----------

    @Test
    void criaOrcamentoParaCategoriaDeDespesaAtiva() {
        Categoria alimentacao = categoria(10L, "Alimentação", TipoLancamento.DESPESA, true);
        when(categoriaService.buscar(1L, 10L)).thenReturn(alimentacao);

        OrcamentoResponse r = service.criar(1L, new OrcamentoRequest(10L, new BigDecimal("1500.5"), DEZ));

        assertThat(r.id()).isEqualTo(50L);
        assertThat(r.categoriaNome()).isEqualTo("Alimentação");
        assertThat(r.valorLimite()).isEqualByComparingTo("1500.50");
        assertThat(r.valorLimite().scale()).isEqualTo(2);
        assertThat(r.competenciaInicio()).isEqualTo(DEZ);
    }

    @Test
    void naoCriaParaCategoriaDeReceitaOuInativa() {
        when(categoriaService.buscar(1L, 20L)).thenReturn(categoria(20L, "Salário", TipoLancamento.RECEITA, true));
        when(categoriaService.buscar(1L, 11L)).thenReturn(categoria(11L, "Academia", TipoLancamento.DESPESA, false));

        assertThatThrownBy(() -> service.criar(1L, new OrcamentoRequest(20L, BigDecimal.TEN, DEZ)))
                .isInstanceOf(RegraNegocioException.class).extracting("codigo").isEqualTo("CATEGORIA_NAO_DESPESA");
        assertThatThrownBy(() -> service.criar(1L, new OrcamentoRequest(11L, BigDecimal.TEN, DEZ)))
                .isInstanceOf(RegraNegocioException.class).extracting("codigo").isEqualTo("CATEGORIA_INATIVA");
        verify(orcamentoRepository, never()).save(any());
    }

    @Test
    void duplicidadeDeCategoriaECompetenciaRetornaConflito() {
        when(categoriaService.buscar(1L, 10L)).thenReturn(categoria(10L, "Alimentação", TipoLancamento.DESPESA, true));
        when(orcamentoRepository.existsByUsuarioIdAndCategoriaIdAndCompetenciaInicio(1L, 10L, DEZ)).thenReturn(true);

        assertThatThrownBy(() -> service.criar(1L, new OrcamentoRequest(10L, BigDecimal.TEN, DEZ)))
                .isInstanceOf(ConflitoException.class).extracting("codigo").isEqualTo("ORCAMENTO_DUPLICADO");
    }

    @Test
    void atualizaValorEInicioIgnorandoOProprioRegistroNaDuplicidade() {
        Categoria alimentacao = categoria(10L, "Alimentação", TipoLancamento.DESPESA, true);
        Orcamento o = orcamento(50L, alimentacao, "1000", YearMonth.of(2026, 1));
        when(orcamentoRepository.findByIdAndUsuarioId(50L, 1L)).thenReturn(Optional.of(o));
        when(categoriaService.buscar(1L, 10L)).thenReturn(alimentacao);

        OrcamentoResponse r = service.atualizar(1L, 50L, new OrcamentoRequest(10L, new BigDecimal("1200"), DEZ));

        assertThat(r.valorLimite()).isEqualByComparingTo("1200.00");
        assertThat(o.getCompetenciaInicio()).isEqualTo(DEZ);
        verify(orcamentoRepository).existsByUsuarioIdAndCategoriaIdAndCompetenciaInicioAndIdNot(1L, 10L, DEZ, 50L);
    }

    @Test
    void atualizarMudandoParaCategoriaDeReceitaEhRejeitado() {
        Orcamento o = orcamento(50L, categoria(10L, "Alimentação", TipoLancamento.DESPESA, true), "1000", DEZ);
        when(orcamentoRepository.findByIdAndUsuarioId(50L, 1L)).thenReturn(Optional.of(o));
        when(categoriaService.buscar(1L, 20L)).thenReturn(categoria(20L, "Salário", TipoLancamento.RECEITA, true));

        assertThatThrownBy(() -> service.atualizar(1L, 50L, new OrcamentoRequest(20L, BigDecimal.TEN, DEZ)))
                .isInstanceOf(RegraNegocioException.class);
    }

    @Test
    void orcamentoInexistenteOuDeOutroUsuarioRetorna404AoAtualizarERemover() {
        when(orcamentoRepository.findByIdAndUsuarioId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.atualizar(1L, 99L, new OrcamentoRequest(10L, BigDecimal.TEN, DEZ)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.remover(1L, 99L)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void removeOrcamentoDoUsuario() {
        Orcamento o = orcamento(50L, categoria(10L, "Alimentação", TipoLancamento.DESPESA, true), "1000", DEZ);
        when(orcamentoRepository.findByIdAndUsuarioId(50L, 1L)).thenReturn(Optional.of(o));

        service.remover(1L, 50L);

        verify(orcamentoRepository).delete(o);
    }

    @Test
    void listarFiltraPorCategoriaQuandoInformada() {
        Orcamento o = orcamento(50L, categoria(10L, "Alimentação", TipoLancamento.DESPESA, true), "1000", DEZ);
        when(orcamentoRepository.findByUsuarioIdAndCategoriaIdOrderByCompetenciaInicioDesc(1L, 10L)).thenReturn(List.of(o));
        when(orcamentoRepository.findByUsuarioIdOrderByCategoriaNomeAscCompetenciaInicioDesc(1L)).thenReturn(List.of(o, o));

        assertThat(service.listar(1L, 10L)).hasSize(1);
        assertThat(service.listar(1L, null)).hasSize(2);
    }

    // ---------- situação (RF34/RF35) ----------

    @Test
    void vigenteEOOrcamentoDeMaiorInicioAteACompetencia() {
        Categoria alimentacao = categoria(10L, "Alimentação", TipoLancamento.DESPESA, true);
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ)).thenReturn(List.of(
                orcamento(1L, alimentacao, "1000", YearMonth.of(2026, 1)),
                orcamento(2L, alimentacao, "2000", YearMonth.of(2026, 10)),
                orcamento(3L, alimentacao, "500", YearMonth.of(2026, 6))));

        List<SituacaoOrcamentoResponse> r = service.situacoes(1L, DEZ, List.of(despesa(10L, "Alimentação", "1000")));

        assertThat(r).singleElement().satisfies(s -> {
            assertThat(s.limite()).isEqualByComparingTo("2000.00");
            assertThat(s.percentualUsado()).isEqualByComparingTo("50.00");
            assertThat(s.situacao()).isEqualTo(SituacaoOrcamento.DENTRO);
        });
    }

    @Test
    void situacaoUsaOsLimiaresDeAtencaoEEstouro() {
        Categoria c = categoria(10L, "Alimentação", TipoLancamento.DESPESA, true);
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ))
                .thenReturn(List.of(orcamento(1L, c, "1000", DEZ)));

        assertThat(situacaoCom("799.99")).isEqualTo(SituacaoOrcamento.DENTRO);
        assertThat(situacaoCom("800.00")).isEqualTo(SituacaoOrcamento.ATENCAO);
        assertThat(situacaoCom("999.99")).isEqualTo(SituacaoOrcamento.ATENCAO);
        assertThat(situacaoCom("1000.00")).isEqualTo(SituacaoOrcamento.ESTOURADO);
        assertThat(situacaoCom("1500.00")).isEqualTo(SituacaoOrcamento.ESTOURADO);
    }

    @Test
    void percentualDeAlertaDaConfiguracaoMudaOLimiarDeAtencao() {
        config.setAlertaOrcamentoPct(new BigDecimal("50.00"));
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ)).thenReturn(List.of(
                orcamento(1L, categoria(10L, "Alimentação", TipoLancamento.DESPESA, true), "1000", DEZ)));

        assertThat(situacaoCom("500.00")).isEqualTo(SituacaoOrcamento.ATENCAO);
    }

    @Test
    void gastoSomaNaturezasEIgnoraReceitasEIncluiCategoriaSemGasto() {
        Categoria alimentacao = categoria(10L, "Alimentação", TipoLancamento.DESPESA, true);
        Categoria lazer = categoria(11L, "Lazer", TipoLancamento.DESPESA, true);
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ)).thenReturn(List.of(
                orcamento(1L, lazer, "300", DEZ), orcamento(2L, alimentacao, "1000", DEZ)));
        List<TotalPorCategoria> totais = List.of(
                new TotalPorCategoria(10L, "Alimentação", TipoLancamento.DESPESA, Natureza.VARIAVEL, new BigDecimal("400.00")),
                new TotalPorCategoria(10L, "Alimentação", TipoLancamento.DESPESA, Natureza.FIXA, new BigDecimal("200.00")),
                new TotalPorCategoria(10L, "Alimentação", TipoLancamento.RECEITA, Natureza.FIXA, new BigDecimal("9999.00")));

        List<SituacaoOrcamentoResponse> r = service.situacoes(1L, DEZ, totais);

        assertThat(r).extracting(SituacaoOrcamentoResponse::nome).containsExactly("Alimentação", "Lazer");
        assertThat(r.get(0).gasto()).isEqualByComparingTo("600.00");
        assertThat(r.get(1).gasto()).isEqualByComparingTo("0.00");
        assertThat(r.get(1).percentualUsado()).isEqualByComparingTo("0.00");
    }

    @Test
    void semOrcamentosVigentesNaoConsultaConfiguracao() {
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ)).thenReturn(List.of());

        assertThat(service.situacoes(1L, DEZ, List.of())).isEmpty();
        verify(configuracaoRepository, never()).findByUsuarioId(any());
    }

    @Test
    void situacoesSemTotaisCarregaOsGastosDoMes() {
        when(orcamentoRepository.findByUsuarioIdAndCompetenciaInicioLessThanEqual(1L, DEZ)).thenReturn(List.of(
                orcamento(1L, categoria(10L, "Alimentação", TipoLancamento.DESPESA, true), "1000", DEZ)));
        when(lancamentoRepository.somarPorCategoria(1L, DEZ)).thenReturn(List.of(despesa(10L, "Alimentação", "850")));

        assertThat(service.situacoes(1L, DEZ)).singleElement()
                .satisfies(s -> assertThat(s.situacao()).isEqualTo(SituacaoOrcamento.ATENCAO));
    }

    // ---------- helpers ----------

    private SituacaoOrcamento situacaoCom(String gasto) {
        return service.situacoes(1L, DEZ, List.of(despesa(10L, "Alimentação", gasto))).get(0).situacao();
    }

    private static TotalPorCategoria despesa(long categoriaId, String nome, String total) {
        return new TotalPorCategoria(categoriaId, nome, TipoLancamento.DESPESA, Natureza.VARIAVEL, new BigDecimal(total));
    }

    private Categoria categoria(long id, String nome, TipoLancamento tipo, boolean ativa) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setUsuario(usuario);
        c.setNome(nome);
        c.setTipo(tipo);
        c.setAtiva(ativa);
        return c;
    }

    private Orcamento orcamento(long id, Categoria categoria, String limite, YearMonth inicio) {
        Orcamento o = new Orcamento();
        o.setId(id);
        o.setUsuario(usuario);
        o.setCategoria(categoria);
        o.setValorLimite(new BigDecimal(limite).setScale(2));
        o.setCompetenciaInicio(inicio);
        return o;
    }
}
