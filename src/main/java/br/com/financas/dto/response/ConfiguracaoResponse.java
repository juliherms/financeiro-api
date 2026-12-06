package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

public record ConfiguracaoResponse(
        BigDecimal saldoInicial,
        YearMonth competenciaSaldoInicial,
        Integer mesesMediaVariaveis,
        Integer horizonteProjecaoMeses,
        boolean incluirReceitasVariaveisNaProjecao,
        BigDecimal ajusteOtimistaPercentual,
        BigDecimal ajustePessimistaPercentual,
        BigDecimal percentualAlertaOrcamento) {
}
