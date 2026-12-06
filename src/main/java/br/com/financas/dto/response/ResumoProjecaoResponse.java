package br.com.financas.dto.response;

import java.time.YearMonth;
import java.util.List;

/** Destaques do cenário BASE: menor saldo acumulado e meses com saldo acumulado negativo. */
public record ResumoProjecaoResponse(
        PontoSaldoResponse menorSaldoAcumuladoBase,
        List<YearMonth> mesesComSaldoNegativoBase) {
}
