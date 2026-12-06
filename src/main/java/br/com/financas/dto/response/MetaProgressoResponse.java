package br.com.financas.dto.response;

import br.com.financas.model.enums.SituacaoMeta;
import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Progresso de uma meta. TAXA_POUPANCA: {@code competencia} avaliada (mês corrente), {@code taxaAtual}
 * (% da receita poupada), {@code percentualAtingido} = taxa ÷ alvo. VALOR_ACUMULADO: {@code saldoAtual}
 * (acumulado até o mês corrente), {@code percentualAtingido} = saldo ÷ alvo, {@code competenciaPrevista}
 * (1º mês do cenário BASE com acumulado ≥ alvo, ou {@code null}) e {@code situacao}. Campos que não se
 * aplicam ao tipo (ou sem base de cálculo) ficam {@code null}.
 */
public record MetaProgressoResponse(
        YearMonth competencia,
        BigDecimal taxaAtual,
        BigDecimal saldoAtual,
        BigDecimal percentualAtingido,
        boolean atingida,
        YearMonth competenciaPrevista,
        SituacaoMeta situacao) {
}
