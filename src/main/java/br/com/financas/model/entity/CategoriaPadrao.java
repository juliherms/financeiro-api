package br.com.financas.model.entity;

import static br.com.financas.model.enums.Natureza.FIXA;
import static br.com.financas.model.enums.Natureza.VARIAVEL;
import static br.com.financas.model.enums.TipoLancamento.DESPESA;
import static br.com.financas.model.enums.TipoLancamento.RECEITA;

import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import lombok.Getter;

/** Categorias copiadas para cada usuário no cadastro (PRD §4.2). */
@Getter
public enum CategoriaPadrao {
    ALUGUEL("Aluguel", DESPESA, FIXA, false),
    EMPRESTIMO("Empréstimo", DESPESA, FIXA, true),
    FINANCIAMENTO("Financiamento", DESPESA, FIXA, true),
    ENERGIA("Energia", DESPESA, FIXA, false),
    AGUA("Água", DESPESA, FIXA, false),
    INTERNET_TELEFONE("Internet/Telefone", DESPESA, FIXA, false),
    ACADEMIA("Academia", DESPESA, FIXA, false),
    ASSINATURA("Assinatura", DESPESA, FIXA, false),
    EDUCACAO("Educação", DESPESA, FIXA, false),
    ALIMENTACAO("Alimentação", DESPESA, VARIAVEL, false),
    TRANSPORTE("Transporte", DESPESA, VARIAVEL, false),
    SAUDE("Saúde", DESPESA, VARIAVEL, false),
    LAZER("Lazer", DESPESA, VARIAVEL, false),
    COMPRAS("Compras", DESPESA, VARIAVEL, false),
    OUTRAS_DESPESAS("Outras despesas", DESPESA, VARIAVEL, false),
    SALARIO("Salário", RECEITA, FIXA, false),
    BONIFICACAO("Bonificação", RECEITA, VARIAVEL, false),
    GANHOS_EXTRAS("Ganhos extras / Freelance", RECEITA, VARIAVEL, false),
    RENDIMENTOS("Rendimentos", RECEITA, VARIAVEL, false),
    OUTRAS_RECEITAS("Outras receitas", RECEITA, VARIAVEL, false);

    private final String nome;
    private final TipoLancamento tipo;
    private final Natureza naturezaPadrao;
    private final boolean divida;

    CategoriaPadrao(String nome, TipoLancamento tipo, Natureza naturezaPadrao, boolean divida) {
        this.nome = nome;
        this.tipo = tipo;
        this.naturezaPadrao = naturezaPadrao;
        this.divida = divida;
    }
}
