package br.com.financas.dto.response;

import java.math.BigDecimal;

/**
 * Totais de receitas ou despesas de uma competência: por natureza (fixas/variáveis) e por status
 * (realizado/previsto). {@code total = fixas + variaveis = realizado + previsto}.
 */
public record TotaisResponse(
        BigDecimal total,
        BigDecimal fixas,
        BigDecimal variaveis,
        BigDecimal realizado,
        BigDecimal previsto) {
}
