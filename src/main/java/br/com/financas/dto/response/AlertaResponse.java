package br.com.financas.dto.response;

import br.com.financas.model.enums.CodigoAlerta;
import br.com.financas.model.enums.ReferenciaTipo;
import br.com.financas.model.enums.Severidade;
import java.time.YearMonth;

/** Alerta calculado (não persistido), RF38; a referência identifica categoria, meta ou lançamento. */
public record AlertaResponse(
        CodigoAlerta codigo,
        Severidade severidade,
        YearMonth competencia,
        String mensagem,
        ReferenciaTipo referenciaTipo,
        Long referenciaId) {
}
