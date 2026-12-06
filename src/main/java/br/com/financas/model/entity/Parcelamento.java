package br.com.financas.model.entity;

import br.com.financas.model.enums.StatusParcelamento;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Dívida em N parcelas mensais (empréstimo/financiamento) — RF23–RF26. */
@Entity
@Table(name = "parcelamento")
@Getter
@Setter
@NoArgsConstructor
public class Parcelamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categoria categoria;

    @Column(nullable = false, length = 120)
    private String descricao;

    @Column(name = "valor_parcela", nullable = false, precision = 15, scale = 2)
    private BigDecimal valorParcela;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "total_parcelas", nullable = false)
    private Integer totalParcelas;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "parcela_inicial", nullable = false)
    private Integer parcelaInicial;

    @Column(name = "data_primeira_parcela", nullable = false)
    private LocalDate dataPrimeiraParcela;

    @Column(name = "valor_contratado", precision = 15, scale = 2)
    private BigDecimal valorContratado;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatusParcelamento status = StatusParcelamento.ATIVO;
}
