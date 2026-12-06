package br.com.financas.dto.response;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    public static TokenResponse bearer(String accessToken, long expiresInSegundos) {
        return new TokenResponse(accessToken, "Bearer", expiresInSegundos);
    }
}
