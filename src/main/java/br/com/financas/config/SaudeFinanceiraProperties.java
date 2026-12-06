package br.com.financas.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Limiares dos indicadores de saúde financeira (PRD §5.4), configuráveis em financas.saude. */
@ConfigurationProperties(prefix = "financas.saude")
public record SaudeFinanceiraProperties(
        TaxaPoupanca taxaPoupanca,
        CustosFixos custosFixos,
        Dividas dividas,
        ReservaEmergencia reservaEmergencia,
        Score score) {

    public record TaxaPoupanca(BigDecimal saudavelMin, BigDecimal atencaoMin) {
    }

    public record CustosFixos(BigDecimal saudavelMax, BigDecimal atencaoMax) {
    }

    public record Dividas(BigDecimal saudavelMax, BigDecimal atencaoMax) {
    }

    public record ReservaEmergencia(BigDecimal saudavelMin, BigDecimal atencaoMin) {
    }

    public record Score(BigDecimal saudavelMin, BigDecimal atencaoMin) {
    }
}
