package br.com.financas.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Ajustes opcionais ao efetivar: valor e data efetivos (RF15). */
public record EfetivarRequest(
        @Positive(message = "O valor deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valor,
        LocalDate data) {
}
