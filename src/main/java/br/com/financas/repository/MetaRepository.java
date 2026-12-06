package br.com.financas.repository;

import br.com.financas.model.entity.Meta;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MetaRepository extends JpaRepository<Meta, Long> {

    Optional<Meta> findByIdAndUsuarioId(Long id, Long usuarioId);

    List<Meta> findByUsuarioIdOrderByNomeAscIdAsc(Long usuarioId);
}
