package br.com.financas.repository;

import java.time.YearMonth;

/** Par (recorrência, competência) que já possui lançamento materializado. */
public record RecorrenciaCompetencia(Long recorrenciaId, YearMonth competencia) {
}
