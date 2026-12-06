package br.com.financas.repository;

import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;

/** Soma de valores por tipo em um intervalo de competências (lançamentos não cancelados). */
public record TotalPorTipo(TipoLancamento tipo, BigDecimal total) {
}
