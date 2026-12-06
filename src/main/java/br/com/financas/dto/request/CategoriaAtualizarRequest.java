package br.com.financas.dto.request;

import br.com.financas.model.enums.Natureza;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** O tipo da categoria é imutável (lançamentos o desnormalizam); ativar/desativar usa endpoints próprios. */
public record CategoriaAtualizarRequest(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres")
        String nome,

        @NotNull(message = "A natureza padrão é obrigatória")
        Natureza naturezaPadrao,

        @NotNull(message = "O campo divida é obrigatório")
        Boolean divida) {
}
