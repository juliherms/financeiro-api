package br.com.financas.model.entity;

import br.com.financas.model.enums.TipoMeta;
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

/** Meta financeira (RF36): taxa de poupança mensal ou valor acumulado. */
@Entity
@Table(name = "meta")
@Getter
@Setter
@NoArgsConstructor
public class Meta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 80)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoMeta tipo;

    @Column(name = "percentual_alvo", precision = 5, scale = 2)
    private BigDecimal percentualAlvo;

    @Column(name = "valor_alvo", precision = 15, scale = 2)
    private BigDecimal valorAlvo;

    @Column(name = "data_alvo")
    private LocalDate dataAlvo;

    @Column(nullable = false)
    private boolean ativa = true;
}
