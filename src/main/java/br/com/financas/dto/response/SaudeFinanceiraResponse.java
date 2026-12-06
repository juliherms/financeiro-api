package br.com.financas.dto.response;

import br.com.financas.model.enums.Classificacao;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

public record SaudeFinanceiraResponse(
        YearMonth competencia,
        List<IndicadorSaudeResponse> indicadores,
        BigDecimal score,
        Classificacao classificacaoGeral) {
}
