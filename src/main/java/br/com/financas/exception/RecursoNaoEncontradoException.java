package br.com.financas.exception;

/** Recurso inexistente ou pertencente a outro usuário (RN04: sempre 404). */
public class RecursoNaoEncontradoException extends RuntimeException {

    public RecursoNaoEncontradoException(String mensagem) {
        super(mensagem);
    }
}
