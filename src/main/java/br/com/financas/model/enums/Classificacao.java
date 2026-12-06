package br.com.financas.model.enums;

/** Classificação de um indicador ou da saúde financeira geral (PRD §5.4). */
public enum Classificacao {
    SAUDAVEL(2), ATENCAO(1), CRITICO(0);

    private final int pontos;

    Classificacao(int pontos) {
        this.pontos = pontos;
    }

    public int pontos() {
        return pontos;
    }
}
