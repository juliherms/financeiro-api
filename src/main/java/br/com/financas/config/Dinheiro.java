package br.com.financas.config;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Regra RN02: BigDecimal com escala 2 e HALF_EVEN em todos os cálculos monetários. */
public final class Dinheiro {

    public static final int ESCALA = 2;
    public static final RoundingMode ARREDONDAMENTO = RoundingMode.HALF_EVEN;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(ESCALA);

    private Dinheiro() {
    }

    public static BigDecimal normalizar(BigDecimal valor) {
        return valor == null ? ZERO : valor.setScale(ESCALA, ARREDONDAMENTO);
    }

    public static BigDecimal percentual(BigDecimal parte, BigDecimal total) {
        if (total == null || total.signum() == 0) {
            return null;
        }
        return parte.multiply(BigDecimal.valueOf(100)).divide(total, ESCALA, ARREDONDAMENTO);
    }
}
