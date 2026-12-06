package br.com.financas.model.enums;

/** Confiabilidade da estimativa de variáveis (RF31), conforme o histórico disponível. */
public enum Confiabilidade {
    ALTA, MEDIA, BAIXA;

    /** ALTA com ≥ 3 meses de histórico, MEDIA com 1–2, BAIXA sem histórico. */
    public static Confiabilidade paraHistorico(int mesesDisponiveis) {
        if (mesesDisponiveis >= 3) {
            return ALTA;
        }
        return mesesDisponiveis >= 1 ? MEDIA : BAIXA;
    }
}
