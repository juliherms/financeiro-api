package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

public record ResumoMensalResponse(
        YearMonth competencia,
        TotaisResponse receitas,
        TotaisResponse despesas,
        BigDecimal saldoMes,
        BigDecimal saldoMesRealizado,
        BigDecimal saldoAcumulado,
        List<CategoriaResumoResponse> porCategoria,
        List<SituacaoOrcamentoResponse> orcamentos) {
}
