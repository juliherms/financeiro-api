package br.com.financas.exception;

/** Login inválido: mensagem genérica, sem diferenciar e-mail inexistente de senha errada. */
public class CredenciaisInvalidasException extends RuntimeException {

    public CredenciaisInvalidasException() {
        super("Credenciais inválidas");
    }
}
