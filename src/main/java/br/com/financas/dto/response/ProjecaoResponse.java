package br.com.financas.dto.response;

import br.com.financas.model.enums.Cenario;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record ProjecaoResponse(
        OffsetDateTime geradoEm,
        BigDecimal saldoAcumuladoInicial,
        ParametrosProjecaoResponse parametros,
        Map<Cenario, List<MesProjetadoResponse>> cenarios,
        ResumoProjecaoResponse resumo) {
}
