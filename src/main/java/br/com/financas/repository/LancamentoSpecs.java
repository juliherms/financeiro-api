package br.com.financas.repository;

import br.com.financas.dto.request.LancamentoFiltro;
import br.com.financas.model.entity.Lancamento;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** Filtros dinâmicos da listagem (RF14). Sempre restringe ao usuário (RN04). */
public final class LancamentoSpecs {

    private LancamentoSpecs() {
    }

    public static Specification<Lancamento> doUsuario(Long usuarioId, LancamentoFiltro filtro) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("usuario").get("id"), usuarioId));
            if (filtro.competencia() != null) {
                p.add(cb.equal(root.get("competencia"), filtro.competencia()));
            }
            if (filtro.tipo() != null) {
                p.add(cb.equal(root.get("tipo"), filtro.tipo()));
            }
            if (filtro.natureza() != null) {
                p.add(cb.equal(root.get("natureza"), filtro.natureza()));
            }
            if (filtro.categoriaId() != null) {
                p.add(cb.equal(root.get("categoria").get("id"), filtro.categoriaId()));
            }
            if (filtro.status() != null) {
                p.add(cb.equal(root.get("status"), filtro.status()));
            }
            return cb.and(p.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }
}
