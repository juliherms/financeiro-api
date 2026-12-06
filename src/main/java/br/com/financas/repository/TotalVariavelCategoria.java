package br.com.financas.repository;

import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;
import java.time.YearMonth;

/** Soma de lançamentos de natureza VARIAVEL por categoria, tipo e competência (não cancelados). */
public record TotalVariavelCategoria(Long categoriaId, YearMonth competencia, TipoLancamento tipo, BigDecimal total) {
}
