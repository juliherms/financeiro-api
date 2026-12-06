package br.com.financas.dto.response;

import br.com.financas.model.enums.SituacaoOrcamento;
import java.math.BigDecimal;

/** Situação do orçamento de uma categoria no mês (RF35). */
public record SituacaoOrcamentoResponse(
        Long categoriaId,
        String nome,
        BigDecimal limite,
        BigDecimal gasto,
        BigDecimal percentualUsado,
        SituacaoOrcamento situacao) {
}
