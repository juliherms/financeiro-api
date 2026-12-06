package br.com.financas.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Cadastro de parcelamento (RF23). {@code parcelaInicial} omitida → 1. A descrição é limitada a
 * 100 caracteres para caber o sufixo " (n/N)" nos lançamentos gerados (máx. 120).
 */
public record ParcelamentoRequest(
        @NotBlank(message = "A descrição é obrigatória")
        @Size(max = 100, message = "A descrição deve ter no máximo 100 caracteres")
        String descricao,

        @NotNull(message = "A categoria é obrigatória")
        Long categoriaId,

        @NotNull(message = "O valor da parcela é obrigatório")
        @Positive(message = "O valor da parcela deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valorParcela,

        @NotNull(message = "O total de parcelas é obrigatório")
        @Min(value = 1, message = "O total de parcelas deve ser de 1 a 600")
        @Max(value = 600, message = "O total de parcelas deve ser de 1 a 600")
        Integer totalParcelas,

        @Min(value = 1, message = "A parcela inicial deve ser no mínimo 1")
        Integer parcelaInicial,

        @NotNull(message = "A data da primeira parcela é obrigatória")
        LocalDate dataPrimeiraParcela,

        @Positive(message = "O valor contratado deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valorContratado) {
}
