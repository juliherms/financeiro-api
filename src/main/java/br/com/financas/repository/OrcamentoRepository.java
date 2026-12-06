package br.com.financas.repository;

import br.com.financas.model.entity.Orcamento;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrcamentoRepository extends JpaRepository<Orcamento, Long> {

    @EntityGraph(attributePaths = "categoria")
    Optional<Orcamento> findByIdAndUsuarioId(Long id, Long usuarioId);

    @EntityGraph(attributePaths = "categoria")
    List<Orcamento> findByUsuarioIdOrderByCategoriaNomeAscCompetenciaInicioDesc(Long usuarioId);

    @EntityGraph(attributePaths = "categoria")
    List<Orcamento> findByUsuarioIdAndCategoriaIdOrderByCompetenciaInicioDesc(Long usuarioId, Long categoriaId);

    /** Candidatos a "orçamento vigente": todos com início ≤ competência (o vigente é o de maior início por categoria). */
    @EntityGraph(attributePaths = "categoria")
    List<Orcamento> findByUsuarioIdAndCompetenciaInicioLessThanEqual(Long usuarioId, YearMonth competencia);

    boolean existsByUsuarioIdAndCategoriaIdAndCompetenciaInicio(Long usuarioId, Long categoriaId,
                                                                YearMonth competenciaInicio);

    boolean existsByUsuarioIdAndCategoriaIdAndCompetenciaInicioAndIdNot(Long usuarioId, Long categoriaId,
                                                                        YearMonth competenciaInicio, Long id);
}
