package br.com.financas.dto.request;

import br.com.financas.model.enums.TipoMeta;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Criação e atualização de meta (RF36). {@code percentualAlvo} é obrigatório em TAXA_POUPANCA e
 * {@code valorAlvo} em VALOR_ACUMULADO (validado no service); o campo do outro tipo é ignorado.
 * {@code ativa} omitida → true (criação) ou valor atual (atualização).
 */
public record MetaRequest(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 80, message = "O nome deve ter no máximo 80 caracteres")
        String nome,

        @NotNull(message = "O tipo é obrigatório")
        TipoMeta tipo,

        @DecimalMin(value = "0.01", message = "O percentual alvo deve ser no mínimo 0,01")
        @DecimalMax(value = "100", message = "O percentual alvo deve ser no máximo 100")
        @Digits(integer = 3, fraction = 2, message = "Percentual alvo inválido")
        BigDecimal percentualAlvo,

        @Positive(message = "O valor alvo deve ser maior que zero")
        @Digits(integer = 13, fraction = 2, message = "Valor alvo inválido (até 13 inteiros e 2 decimais)")
        BigDecimal valorAlvo,

        LocalDate dataAlvo,

        Boolean ativa) {
}
