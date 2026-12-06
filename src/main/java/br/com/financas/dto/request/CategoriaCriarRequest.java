package br.com.financas.dto.request;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoriaCriarRequest(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres")
        String nome,

        @NotNull(message = "O tipo é obrigatório")
        TipoLancamento tipo,

        @NotNull(message = "A natureza padrão é obrigatória")
        Natureza naturezaPadrao,

        /** Opcional; padrão false. */
        Boolean divida) {
}
