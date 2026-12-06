package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.financas.dto.request.CategoriaAtualizarRequest;
import br.com.financas.dto.request.CategoriaCriarRequest;
import br.com.financas.dto.response.CategoriaResponse;
import br.com.financas.exception.ConflitoException;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.mapper.CategoriaMapperImpl;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.CategoriaRepository;
import br.com.financas.repository.UsuarioRepository;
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
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CategoriaServiceTest {

    @Mock CategoriaRepository categoriaRepository;
    @Mock UsuarioRepository usuarioRepository;

    CategoriaService service;
    final Usuario usuario = new Usuario();

    @BeforeEach
    void setUp() {
        usuario.setId(1L);
        service = new CategoriaService(categoriaRepository, usuarioRepository, new CategoriaMapperImpl());
        when(categoriaRepository.save(any(Categoria.class))).thenAnswer(i -> i.getArgument(0));
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(usuario));
    }

    @Test
    @SuppressWarnings("unchecked")
    void criarPadroesGeraAs20CategoriasDoPrd() {
        when(categoriaRepository.saveAll(any())).thenAnswer(i -> i.getArgument(0));

        List<Categoria> criadas = service.criarPadroes(usuario);

        assertThat(criadas).hasSize(20).allMatch(Categoria::isAtiva);
        assertThat(criadas).extracting(Categoria::getNomeNormalizado).doesNotHaveDuplicates();
        assertThat(criadas).filteredOn(Categoria::isDivida).extracting(Categoria::getNome)
                .containsExactlyInAnyOrder("Empréstimo", "Financiamento");
    }

    @Test
    void criarNormalizaNomeEAssumeDividaFalsaPorPadrao() {
        when(categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizado(1L, TipoLancamento.DESPESA, "pet"))
                .thenReturn(false);

        CategoriaResponse r = service.criar(1L,
                new CategoriaCriarRequest("  Pet ", TipoLancamento.DESPESA, Natureza.VARIAVEL, null));

        ArgumentCaptor<Categoria> captor = ArgumentCaptor.forClass(Categoria.class);
        verify(categoriaRepository).save(captor.capture());
        assertThat(captor.getValue().getNome()).isEqualTo("Pet");
        assertThat(captor.getValue().getNomeNormalizado()).isEqualTo("pet");
        assertThat(captor.getValue().getUsuario()).isSameAs(usuario);
        assertThat(r.divida()).isFalse();
        assertThat(r.ativa()).isTrue();
    }

    @Test
    void criarComNomeDuplicadoLancaConflito() {
        when(categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizado(1L, TipoLancamento.DESPESA, "aluguel"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.criar(1L,
                new CategoriaCriarRequest("ALUGUEL", TipoLancamento.DESPESA, Natureza.FIXA, false)))
                .isInstanceOf(ConflitoException.class)
                .extracting("codigo").isEqualTo("CATEGORIA_DUPLICADA");
        verify(categoriaRepository, never()).save(any());
    }

    @Test
    void atualizarMantemTipoEValidaDuplicidadeIgnorandoAPropriaCategoria() {
        Categoria c = categoria(5L, "Lazer", TipoLancamento.DESPESA);
        when(categoriaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(c));
        when(categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizadoAndIdNot(
                1L, TipoLancamento.DESPESA, "diversão", 5L)).thenReturn(false);

        CategoriaResponse r = service.atualizar(1L, 5L,
                new CategoriaAtualizarRequest("Diversão", Natureza.FIXA, true));

        assertThat(r.nome()).isEqualTo("Diversão");
        assertThat(r.tipo()).isEqualTo(TipoLancamento.DESPESA);
        assertThat(r.naturezaPadrao()).isEqualTo(Natureza.FIXA);
        assertThat(r.divida()).isTrue();
    }

    @Test
    void atualizarParaNomeJaUsadoLancaConflito() {
        Categoria c = categoria(5L, "Lazer", TipoLancamento.DESPESA);
        when(categoriaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(c));
        when(categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizadoAndIdNot(
                1L, TipoLancamento.DESPESA, "aluguel", 5L)).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(1L, 5L,
                new CategoriaAtualizarRequest("Aluguel", Natureza.FIXA, false)))
                .isInstanceOf(ConflitoException.class);
        assertThat(c.getNome()).isEqualTo("Lazer");
    }

    @Test
    void desativarEAtivarAlteramApenasAFlag() {
        Categoria c = categoria(5L, "Lazer", TipoLancamento.DESPESA);
        when(categoriaRepository.findByIdAndUsuarioId(5L, 1L)).thenReturn(Optional.of(c));

        service.desativar(1L, 5L);
        assertThat(c.isAtiva()).isFalse();
        service.desativar(1L, 5L); // idempotente
        assertThat(c.isAtiva()).isFalse();
        service.ativar(1L, 5L);
        assertThat(c.isAtiva()).isTrue();
    }

    @Test
    void categoriaInexistenteOuDeOutroUsuarioRetorna404() {
        when(categoriaRepository.findByIdAndUsuarioId(eq(9L), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscar(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.desativar(1L, 9L)).isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.atualizar(1L, 9L,
                new CategoriaAtualizarRequest("X", Natureza.FIXA, false)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarMapeiaResultadosDoRepositorio() {
        Categoria c = categoria(5L, "Lazer", TipoLancamento.DESPESA);
        when(categoriaRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(c));

        List<CategoriaResponse> lista = service.listar(1L, TipoLancamento.DESPESA, true);

        assertThat(lista).singleElement().satisfies(r -> assertThat(r.nome()).isEqualTo("Lazer"));
    }

    private Categoria categoria(Long id, String nome, TipoLancamento tipo) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setUsuario(usuario);
        c.setNome(nome);
        c.setTipo(tipo);
        c.setNaturezaPadrao(Natureza.VARIAVEL);
        c.setAtiva(true);
        return c;
    }
}
