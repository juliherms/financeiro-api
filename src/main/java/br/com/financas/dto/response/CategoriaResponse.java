package br.com.financas.dto.response;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;

public record CategoriaResponse(
        Long id,
        String nome,
        TipoLancamento tipo,
        Natureza naturezaPadrao,
        boolean divida,
        boolean ativa) {
}
