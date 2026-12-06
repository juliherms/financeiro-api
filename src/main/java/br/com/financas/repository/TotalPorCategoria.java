package br.com.financas.repository;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;

/** Soma de valores por categoria (e natureza do lançamento) em uma competência. */
public record TotalPorCategoria(
        Long categoriaId,
        String nome,
        TipoLancamento tipo,
        Natureza natureza,
        BigDecimal total) {
}
