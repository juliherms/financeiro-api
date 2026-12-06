package br.com.financas.dto.response;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;

/** {@code percentualDespesas} só é preenchido para despesas (valor ÷ total de despesas). */
public record CategoriaResumoResponse(
        Long categoriaId,
        String nome,
        TipoLancamento tipo,
        Natureza natureza,
        BigDecimal valor,
        BigDecimal percentualDespesas) {
}
