package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Um mês da série (RF28): totais de receitas e despesas, saldo do mês e saldo acumulado. */
public record SerieMensalResponse(
        YearMonth competencia,
        BigDecimal receitas,
        BigDecimal despesas,
        BigDecimal saldoMes,
        BigDecimal saldoAcumulado) {
}
