package br.com.financas.dto.response;

import br.com.financas.model.enums.StatusParcelamento;
import java.math.BigDecimal;
import java.time.LocalDate;

public record ParcelamentoResponse(
        Long id,
        String descricao,
        Long categoriaId,
        String categoriaNome,
        BigDecimal valorParcela,
        Integer totalParcelas,
        Integer parcelaInicial,
        LocalDate dataPrimeiraParcela,
        BigDecimal valorContratado,
        StatusParcelamento status) {
}
