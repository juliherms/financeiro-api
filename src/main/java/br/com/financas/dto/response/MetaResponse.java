package br.com.financas.dto.response;

import br.com.financas.model.enums.TipoMeta;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Meta com progresso; {@code progresso} é {@code null} para metas inativas. */
public record MetaResponse(
        Long id,
        String nome,
        TipoMeta tipo,
        BigDecimal percentualAlvo,
        BigDecimal valorAlvo,
        LocalDate dataAlvo,
        boolean ativa,
        MetaProgressoResponse progresso) {
}
