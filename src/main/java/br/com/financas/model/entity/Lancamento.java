package br.com.financas.model.entity;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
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
import java.time.LocalDateTime;
import java.time.YearMonth;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "lancamento")
@Getter
@Setter
@NoArgsConstructor
public class Lancamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categoria categoria;

    /** Desnormalizado da categoria para permitir agregações sem join (RF10). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoLancamento tipo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Natureza natureza;

    @Column(nullable = false, length = 120)
    private String descricao;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal valor;

    @Column(nullable = false)
    private LocalDate data;

    /** Sempre derivada de {@link #data} (RF13). */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 7)
    private YearMonth competencia;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatusLancamento status;

    @Column(length = 500)
    private String observacao;

    /** Preenchido na Fase 3 (lançamentos gerados por recorrência). */
    @Column(name = "recorrencia_id")
    private Long recorrenciaId;

    /** Preenchido na Fase 3 (lançamentos gerados por parcelamento). */
    @Column(name = "parcelamento_id")
    private Long parcelamentoId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "numero_parcela")
    private Integer numeroParcela;

    @Column(name = "editado_manualmente", nullable = false)
    private boolean editadoManualmente;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm;

    public boolean isGerado() {
        return recorrenciaId != null || parcelamentoId != null;
    }

    public void definirData(LocalDate novaData) {
        this.data = novaData;
        this.competencia = YearMonth.from(novaData);
    }
}
