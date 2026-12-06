package br.com.financas.exception;

import lombok.Getter;

/** Conflito de unicidade (HTTP 409). */
@Getter
public class ConflitoException extends RuntimeException {

    private final String codigo;

    public ConflitoException(String codigo, String mensagem) {
        super(mensagem);
        this.codigo = codigo;
    }
}
