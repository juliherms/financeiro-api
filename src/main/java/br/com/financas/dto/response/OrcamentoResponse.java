package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

public record OrcamentoResponse(
        Long id,
        Long categoriaId,
        String categoriaNome,
        BigDecimal valorLimite,
        YearMonth competenciaInicio) {
}
