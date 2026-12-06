package br.com.financas.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.YearMonth;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "configuracao_financeira")
@Getter
@Setter
@NoArgsConstructor
public class ConfiguracaoFinanceira {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private Usuario usuario;

    @Column(name = "saldo_inicial", nullable = false, precision = 15, scale = 2)
    private BigDecimal saldoInicial;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "competencia_saldo_inicial", nullable = false, length = 7)
    private YearMonth competenciaSaldoInicial;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "meses_media_variaveis", nullable = false)
    private Integer mesesMediaVariaveis;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "horizonte_projecao_meses", nullable = false)
    private Integer horizonteProjecaoMeses;

    @Column(name = "incluir_receitas_variaveis", nullable = false)
    private boolean incluirReceitasVariaveis;

    @Column(name = "ajuste_otimista_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal ajusteOtimistaPct;

    @Column(name = "ajuste_pessimista_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal ajustePessimistaPct;

    @Column(name = "alerta_orcamento_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal alertaOrcamentoPct;
}
