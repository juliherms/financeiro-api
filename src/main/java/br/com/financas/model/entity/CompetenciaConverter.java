package br.com.financas.model.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.YearMonth;

/** Persiste YearMonth como CHAR(7) no formato YYYY-MM (ISO-8601). */
@Converter(autoApply = true)
public class CompetenciaConverter implements AttributeConverter<YearMonth, String> {

    @Override
    public String convertToDatabaseColumn(YearMonth competencia) {
        return competencia == null ? null : competencia.toString();
    }

    @Override
    public YearMonth convertToEntityAttribute(String valor) {
        return valor == null ? null : YearMonth.parse(valor.trim());
    }
}
