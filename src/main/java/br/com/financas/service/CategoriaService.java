package br.com.financas.service;

import br.com.financas.dto.request.CategoriaAtualizarRequest;
import br.com.financas.dto.request.CategoriaCriarRequest;
import br.com.financas.dto.response.CategoriaResponse;
import br.com.financas.exception.ConflitoException;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.mapper.CategoriaMapper;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.CategoriaPadrao;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.CategoriaRepository;
import br.com.financas.repository.UsuarioRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoriaService {

    private final CategoriaRepository categoriaRepository;
    private final UsuarioRepository usuarioRepository;
    private final CategoriaMapper mapper;

    public CategoriaService(CategoriaRepository categoriaRepository, UsuarioRepository usuarioRepository,
                            CategoriaMapper mapper) {
        this.categoriaRepository = categoriaRepository;
        this.usuarioRepository = usuarioRepository;
        this.mapper = mapper;
    }

    /** RF03: copia as categorias padrão para o usuário recém-cadastrado. */
    @Transactional
    public List<Categoria> criarPadroes(Usuario usuario) {
        List<Categoria> categorias = Arrays.stream(CategoriaPadrao.values())
                .map(padrao -> {
                    Categoria c = new Categoria();
                    c.setUsuario(usuario);
                    c.setNome(padrao.getNome());
                    c.setTipo(padrao.getTipo());
                    c.setNaturezaPadrao(padrao.getNaturezaPadrao());
                    c.setDivida(padrao.isDivida());
                    c.setAtiva(true);
                    return c;
                })
                .toList();
        return categoriaRepository.saveAll(categorias);
    }

    @Transactional(readOnly = true)
    public List<CategoriaResponse> listar(Long usuarioId, TipoLancamento tipo, Boolean ativa) {
        Specification<Categoria> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("usuario").get("id"), usuarioId));
            if (tipo != null) {
                p.add(cb.equal(root.get("tipo"), tipo));
            }
            if (ativa != null) {
                p.add(cb.equal(root.get("ativa"), ativa));
            }
            return cb.and(p.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return categoriaRepository.findAll(spec, Sort.by("tipo", "nomeNormalizado")).stream()
                .map(mapper::toResponse)
                .toList();
    }

    /** RF06/RF08: nome único por usuário e tipo, sem diferenciar maiúsculas/minúsculas. */
    @Transactional
    public CategoriaResponse criar(Long usuarioId, CategoriaCriarRequest request) {
        String normalizado = Categoria.normalizar(request.nome());
        if (categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizado(usuarioId, request.tipo(), normalizado)) {
            throw nomeDuplicado(request.nome());
        }
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado."));
        Categoria c = new Categoria();
        c.setUsuario(usuario);
        c.setNome(request.nome());
        c.setTipo(request.tipo());
        c.setNaturezaPadrao(request.naturezaPadrao());
        c.setDivida(Boolean.TRUE.equals(request.divida()));
        c.setAtiva(true);
        return mapper.toResponse(categoriaRepository.save(c));
    }

    @Transactional
    public CategoriaResponse atualizar(Long usuarioId, Long id, CategoriaAtualizarRequest request) {
        Categoria c = buscar(usuarioId, id);
        String normalizado = Categoria.normalizar(request.nome());
        if (categoriaRepository.existsByUsuarioIdAndTipoAndNomeNormalizadoAndIdNot(
                usuarioId, c.getTipo(), normalizado, id)) {
            throw nomeDuplicado(request.nome());
        }
        c.setNome(request.nome());
        c.setNaturezaPadrao(request.naturezaPadrao());
        c.setDivida(request.divida());
        return mapper.toResponse(categoriaRepository.save(c));
    }

    /** RF07: categorias nunca são excluídas fisicamente; apenas desativadas (idempotente). */
    @Transactional
    public void desativar(Long usuarioId, Long id) {
        buscar(usuarioId, id).setAtiva(false);
    }

    @Transactional
    public void ativar(Long usuarioId, Long id) {
        buscar(usuarioId, id).setAtiva(true);
    }

    /** Usado por outros services; recurso de outro usuário resulta em 404 (RN04). */
    @Transactional(readOnly = true)
    public Categoria buscar(Long usuarioId, Long id) {
        return categoriaRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Categoria não encontrada."));
    }

    private static ConflitoException nomeDuplicado(String nome) {
        return new ConflitoException("CATEGORIA_DUPLICADA",
                "Já existe uma categoria '" + nome.trim() + "' deste tipo.");
    }
}
