package br.com.financas.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Detalhe do parcelamento (RF26).
 * {@code parcelasPagas}: parcelas REALIZADAS; {@code parcelasRestantes}: parcelas PREVISTAS;
 * {@code valorPago}: soma dos lançamentos REALIZADOS do parcelamento (inclui a quitação, se houver);
 * {@code saldoDevedorEstimado}: parcelasRestantes × valorParcela;
 * {@code dataUltimaParcela}: maior data entre as parcelas geradas.
 */
public record ParcelamentoDetalheResponse(
        ParcelamentoResponse parcelamento,
        int parcelasPagas,
        int parcelasRestantes,
        BigDecimal valorPago,
        BigDecimal saldoDevedorEstimado,
        LocalDate dataUltimaParcela,
        List<LancamentoResponse> parcelas,
        LancamentoResponse lancamentoQuitacao) {
}
