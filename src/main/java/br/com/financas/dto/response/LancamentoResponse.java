package br.com.financas.dto.response;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

public record LancamentoResponse(
        Long id,
        String descricao,
        BigDecimal valor,
        LocalDate data,
        YearMonth competencia,
        TipoLancamento tipo,
        Natureza natureza,
        StatusLancamento status,
        String observacao,
        Long categoriaId,
        String categoriaNome,
        Long recorrenciaId,
        Long parcelamentoId,
        Integer numeroParcela,
        boolean editadoManualmente,
        LocalDateTime criadoEm,
        LocalDateTime atualizadoEm) {
}
