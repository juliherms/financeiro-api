package br.com.financas.dto.response;

import br.com.financas.model.enums.Classificacao;
import br.com.financas.model.enums.CodigoIndicador;
import br.com.financas.model.enums.UnidadeIndicador;
import java.math.BigDecimal;

/** Um indicador de saúde financeira; {@code valor} é {@code null} quando não mensurável. */
public record IndicadorSaudeResponse(
        CodigoIndicador codigo,
        BigDecimal valor,
        UnidadeIndicador unidade,
        Classificacao classificacao) {
}
