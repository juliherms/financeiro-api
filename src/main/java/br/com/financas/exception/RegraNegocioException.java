package br.com.financas.exception;

import lombok.Getter;

/** Violação de regra de negócio (HTTP 422). */
@Getter
public class RegraNegocioException extends RuntimeException {

    private final String codigo;

    public RegraNegocioException(String codigo, String mensagem) {
        super(mensagem);
        this.codigo = codigo;
    }
}
