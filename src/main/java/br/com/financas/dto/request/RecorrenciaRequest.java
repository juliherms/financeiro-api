package br.com.financas.dto.request;

import br.com.financas.model.enums.Natureza;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Criação e atualização de recorrência mensal (RF17/RF18).
 * {@code natureza} omitida → natureza padrão da categoria (criação) ou valor atual (atualização).
 * {@code ativa} omitida → true (criação) ou valor atual (atualização).
 */
public record RecorrenciaRequest(
        @NotBlank(message = "A descrição é obrigatória")
        @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres")
        String descricao,

        @NotNull(message = "A categoria é obrigatória")
        Long categoriaId,

        Natureza natureza,

        @NotNull(message = "O valor é obrigatório")
        @Positive(message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valor,

        @NotNull(message = "O dia de vencimento é obrigatório")
        @Min(value = 1, message = "O dia de vencimento deve ser de 1 a 31")
        @Max(value = 31, message = "O dia de vencimento deve ser de 1 a 31")
        Integer diaVencimento,

        @NotNull(message = "A competência de início é obrigatória")
        YearMonth competenciaInicio,

        YearMonth competenciaFim,

        Boolean ativa) {
}
