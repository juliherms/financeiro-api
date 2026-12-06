package br.com.financas.repository;

import br.com.financas.model.entity.Recorrencia;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RecorrenciaRepository extends JpaRepository<Recorrencia, Long> {

    @EntityGraph(attributePaths = "categoria")
    Optional<Recorrencia> findByIdAndUsuarioId(Long id, Long usuarioId);

    @EntityGraph(attributePaths = "categoria")
    List<Recorrencia> findByUsuarioIdOrderByDescricaoAscIdAsc(Long usuarioId);

    @EntityGraph(attributePaths = "categoria")
    List<Recorrencia> findByUsuarioIdAndAtivaOrderByDescricaoAscIdAsc(Long usuarioId, boolean ativa);

    @EntityGraph(attributePaths = {"categoria", "usuario"})
    List<Recorrencia> findByUsuarioIdAndAtivaTrue(Long usuarioId);

    /** Usuários com ao menos uma recorrência ativa (usado pelo job diário). */
    @Query("select distinct r.usuario.id from Recorrencia r where r.ativa = true")
    List<Long> findUsuarioIdsComRecorrenciaAtiva();
}
