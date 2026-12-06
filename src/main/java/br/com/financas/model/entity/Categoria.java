package br.com.financas.model.entity;

import br.com.financas.model.enums.Natureza;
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
import java.util.Locale;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "categoria")
@Getter
@Setter
@NoArgsConstructor
public class Categoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 60)
    private String nome;

    /** lower(trim(nome)); mantido por setNome() para a unicidade case-insensitive (RF08). */
    @Column(name = "nome_normalizado", nullable = false, length = 60)
    private String nomeNormalizado;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoLancamento tipo;

    @Enumerated(EnumType.STRING)
    @Column(name = "natureza_padrao", nullable = false, length = 10)
    private Natureza naturezaPadrao;

    @Column(nullable = false)
    private boolean divida;

    @Column(nullable = false)
    private boolean ativa = true;

    public void setNome(String nome) {
        this.nome = nome == null ? null : nome.trim();
        this.nomeNormalizado = normalizar(nome);
    }

    public static String normalizar(String nome) {
        return nome == null ? null : nome.trim().toLowerCase(Locale.ROOT);
    }
}
