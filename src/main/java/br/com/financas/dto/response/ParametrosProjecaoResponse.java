package br.com.financas.dto.response;

import java.math.BigDecimal;

/** Parâmetros da configuração do usuário usados na projeção. */
public record ParametrosProjecaoResponse(
        int mesesMediaVariaveis,
        boolean incluirReceitasVariaveis,
        BigDecimal ajusteOtimistaPct,
        BigDecimal ajustePessimistaPct) {
}
