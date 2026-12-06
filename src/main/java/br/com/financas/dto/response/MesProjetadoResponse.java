package br.com.financas.dto.response;

import br.com.financas.model.enums.Confiabilidade;
import java.math.BigDecimal;
import java.time.YearMonth;

/** Um mês projetado em um cenário (PRD §5.3). */
public record MesProjetadoResponse(
        YearMonth competencia,
        BigDecimal receitasFixas,
        BigDecimal receitasVariaveis,
        BigDecimal despesasFixas,
        BigDecimal despesasVariaveis,
        BigDecimal saldoMes,
        BigDecimal saldoAcumulado,
        Confiabilidade confiabilidade) {
}
