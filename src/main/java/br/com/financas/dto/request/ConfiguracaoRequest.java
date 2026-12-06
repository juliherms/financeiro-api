package br.com.financas.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.YearMonth;

public record ConfiguracaoRequest(
        @NotNull(message = "O saldo inicial é obrigatório")
        @Digits(integer = 13, fraction = 2, message = "Saldo inicial inválido (até 13 inteiros e 2 decimais)")
        BigDecimal saldoInicial,

        @NotNull(message = "A competência do saldo inicial é obrigatória")
        YearMonth competenciaSaldoInicial,

        @NotNull(message = "mesesMediaVariaveis é obrigatório")
        @Min(value = 1, message = "mesesMediaVariaveis deve ser no mínimo 1")
        @Max(value = 12, message = "mesesMediaVariaveis deve ser no máximo 12")
        Integer mesesMediaVariaveis,

        @NotNull(message = "horizonteProjecaoMeses é obrigatório")
        @Min(value = 1, message = "horizonteProjecaoMeses deve ser no mínimo 1")
        @Max(value = 24, message = "horizonteProjecaoMeses deve ser no máximo 24")
        Integer horizonteProjecaoMeses,

        @NotNull(message = "incluirReceitasVariaveisNaProjecao é obrigatório")
        Boolean incluirReceitasVariaveisNaProjecao,

        @NotNull(message = "ajusteOtimistaPercentual é obrigatório")
        @DecimalMin(value = "0", message = "ajusteOtimistaPercentual deve ser no mínimo 0")
        @DecimalMax(value = "50", message = "ajusteOtimistaPercentual deve ser no máximo 50")
        @Digits(integer = 3, fraction = 2, message = "ajusteOtimistaPercentual inválido")
        BigDecimal ajusteOtimistaPercentual,

        @NotNull(message = "ajustePessimistaPercentual é obrigatório")
        @DecimalMin(value = "0", message = "ajustePessimistaPercentual deve ser no mínimo 0")
        @DecimalMax(value = "100", message = "ajustePessimistaPercentual deve ser no máximo 100")
        @Digits(integer = 3, fraction = 2, message = "ajustePessimistaPercentual inválido")
        BigDecimal ajustePessimistaPercentual,

        @NotNull(message = "percentualAlertaOrcamento é obrigatório")
        @DecimalMin(value = "50", message = "percentualAlertaOrcamento deve ser no mínimo 50")
        @DecimalMax(value = "100", message = "percentualAlertaOrcamento deve ser no máximo 100")
        @Digits(integer = 3, fraction = 2, message = "percentualAlertaOrcamento inválido")
        BigDecimal percentualAlertaOrcamento) {
}
