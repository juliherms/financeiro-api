package br.com.financas.dto.request;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import java.time.YearMonth;

public record LancamentoFiltro(
        YearMonth competencia,
        TipoLancamento tipo,
        Natureza natureza,
        Long categoriaId,
        StatusLancamento status) {
}
