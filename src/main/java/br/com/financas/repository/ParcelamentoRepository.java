package br.com.financas.repository;

import br.com.financas.model.entity.Parcelamento;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParcelamentoRepository extends JpaRepository<Parcelamento, Long> {

    @EntityGraph(attributePaths = "categoria")
    Optional<Parcelamento> findByIdAndUsuarioId(Long id, Long usuarioId);

    @EntityGraph(attributePaths = "categoria")
    List<Parcelamento> findByUsuarioIdOrderByIdDesc(Long usuarioId);
}
