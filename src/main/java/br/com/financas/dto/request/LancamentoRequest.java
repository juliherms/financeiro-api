package br.com.financas.dto.request;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Criação e atualização de lançamento. O tipo vem da categoria (RF10).
 * {@code natureza} e {@code status} são opcionais: na criação assumem os padrões (RF11/RF12);
 * na atualização, se omitidos, mantêm o valor atual.
 */
public record LancamentoRequest(
        @NotBlank(message = "A descrição é obrigatória")
        @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres")
        String descricao,

        @NotNull(message = "O valor é obrigatório")
        @Positive(message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valor,

        @NotNull(message = "A data é obrigatória")
        LocalDate data,

        @NotNull(message = "A categoria é obrigatória")
        Long categoriaId,

        Natureza natureza,

        StatusLancamento status,

        @Size(max = 500, message = "A observação deve ter no máximo 500 caracteres")
        String observacao) {
}
