package br.com.financas.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Quitação antecipada (RF25). Sem {@code valorQuitacao} apenas cancela as parcelas previstas. */
public record QuitacaoRequest(
        @Positive(message = "O valor da quitação deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valorQuitacao,

        @NotNull(message = "A data é obrigatória")
        LocalDate data) {
}
