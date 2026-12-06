package br.com.financas.repository;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;
import java.time.YearMonth;

/** Soma de valores por competência, tipo, natureza e status (lançamentos não cancelados). */
public record TotalPorCompetencia(
        YearMonth competencia,
        TipoLancamento tipo,
        Natureza natureza,
        StatusLancamento status,
        BigDecimal total) {
}
