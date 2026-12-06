package br.com.financas.security;

import org.springframework.security.oauth2.jwt.Jwt;

/** Obtém o usuário logado exclusivamente pelo token; nunca de corpo/rota (PRD §9). */
public final class UsuarioAutenticado {

    private UsuarioAutenticado() {
    }

    public static Long id(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
