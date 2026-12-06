package br.com.financas.dto.response;

import br.com.financas.model.enums.Natureza;
import java.math.BigDecimal;
import java.time.YearMonth;

public record RecorrenciaResponse(
        Long id,
        String descricao,
        Long categoriaId,
        String categoriaNome,
        Natureza natureza,
        BigDecimal valor,
        Integer diaVencimento,
        YearMonth competenciaInicio,
        YearMonth competenciaFim,
        boolean ativa) {
}
