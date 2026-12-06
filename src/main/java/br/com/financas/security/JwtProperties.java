package br.com.financas.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "financas.jwt")
public record JwtProperties(String secret, long expirationMinutes) {
}
