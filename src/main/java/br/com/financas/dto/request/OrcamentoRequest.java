package br.com.financas.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.YearMonth;

/** Criação e atualização de orçamento por categoria de despesa (RF33). */
public record OrcamentoRequest(
        @NotNull(message = "A categoria é obrigatória")
        Long categoriaId,

        @NotNull(message = "O valor limite é obrigatório")
        @Positive(message = "O valor limite deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valorLimite,

        @NotNull(message = "A competência de início é obrigatória")
        YearMonth competenciaInicio) {
}
