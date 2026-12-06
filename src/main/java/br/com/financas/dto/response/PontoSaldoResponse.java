package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

public record PontoSaldoResponse(YearMonth competencia, BigDecimal valor) {
}
