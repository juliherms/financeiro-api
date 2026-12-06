package br.com.financas.repository;

import br.com.financas.model.entity.Categoria;
import br.com.financas.model.enums.TipoLancamento;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CategoriaRepository extends JpaRepository<Categoria, Long>, JpaSpecificationExecutor<Categoria> {

    List<Categoria> findByUsuarioId(Long usuarioId);

    Optional<Categoria> findByIdAndUsuarioId(Long id, Long usuarioId);

    boolean existsByUsuarioIdAndTipoAndNomeNormalizado(Long usuarioId, TipoLancamento tipo, String nomeNormalizado);

    boolean existsByUsuarioIdAndTipoAndNomeNormalizadoAndIdNot(Long usuarioId, TipoLancamento tipo,
                                                               String nomeNormalizado, Long id);
}
