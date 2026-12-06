package br.com.financas.model.entity;

import br.com.financas.model.enums.Natureza;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Regra mensal que gera um lançamento PREVISTO por competência (RF17–RF22). */
@Entity
@Table(name = "recorrencia")
@Getter
@Setter
@NoArgsConstructor
public class Recorrencia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categoria categoria;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Natureza natureza;

    @Column(nullable = false, length = 120)
    private String descricao;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal valor;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "dia_vencimento", nullable = false)
    private Integer diaVencimento;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "competencia_inicio", nullable = false, length = 7)
    private YearMonth competenciaInicio;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "competencia_fim", length = 7)
    private YearMonth competenciaFim;

    @Column(nullable = false)
    private boolean ativa = true;

    /** A competência está entre início e fim (ignora o flag ativa). */
    public boolean contemCompetencia(YearMonth competencia) {
        return !competencia.isBefore(competenciaInicio)
                && (competenciaFim == null || !competencia.isAfter(competenciaFim));
    }

    /** RF20: se o dia não existe no mês (ex.: 31 em fevereiro), usa o último dia do mês. */
    public LocalDate dataEm(YearMonth competencia) {
        return competencia.atDay(Math.min(diaVencimento, competencia.lengthOfMonth()));
    }
}
