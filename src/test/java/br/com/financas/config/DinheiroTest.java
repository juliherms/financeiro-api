package br.com.financas.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** RN02: escala 2 e HALF_EVEN (arredondamento bancário) em todos os cálculos monetários. */
class DinheiroTest {

    @Test
    void normalizarUsaEscala2() {
        assertThat(Dinheiro.normalizar(new BigDecimal("10"))).isEqualTo(new BigDecimal("10.00"));
        assertThat(Dinheiro.normalizar(new BigDecimal("10.5")).scale()).isEqualTo(2);
    }

    @Test
    void normalizarArredondaMeioParaOParMaisProximo() {
        assertThat(Dinheiro.normalizar(new BigDecimal("0.125"))).isEqualTo(new BigDecimal("0.12"));
        assertThat(Dinheiro.normalizar(new BigDecimal("0.135"))).isEqualTo(new BigDecimal("0.14"));
        assertThat(Dinheiro.normalizar(new BigDecimal("2.675"))).isEqualTo(new BigDecimal("2.68"));
        assertThat(Dinheiro.normalizar(new BigDecimal("2.665"))).isEqualTo(new BigDecimal("2.66"));
    }

    @Test
    void normalizarNuloViraZeroComEscala2() {
        assertThat(Dinheiro.normalizar(null)).isEqualTo(new BigDecimal("0.00"));
        assertThat(Dinheiro.ZERO.scale()).isEqualTo(2);
    }

    @Test
    void percentualTemEscala2ArredondaHalfEvenENuloSemTotal() {
        assertThat(Dinheiro.percentual(new BigDecimal("1"), new BigDecimal("3"))).isEqualTo(new BigDecimal("33.33"));
        assertThat(Dinheiro.percentual(new BigDecimal("1"), new BigDecimal("8"))).isEqualTo(new BigDecimal("12.50"));
        // 0,125% -> 0,12 (par), 0,375% -> 0,38 (par)
        assertThat(Dinheiro.percentual(new BigDecimal("0.125"), new BigDecimal("100"))).isEqualTo(new BigDecimal("0.12"));
        assertThat(Dinheiro.percentual(new BigDecimal("0.375"), new BigDecimal("100"))).isEqualTo(new BigDecimal("0.38"));
        assertThat(Dinheiro.percentual(new BigDecimal("5"), BigDecimal.ZERO)).isNull();
        assertThat(Dinheiro.percentual(new BigDecimal("5"), null)).isNull();
    }
}
