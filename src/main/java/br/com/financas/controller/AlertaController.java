package br.com.financas.controller;

import br.com.financas.dto.response.AlertaResponse;
import br.com.financas.service.AlertaService;
import java.util.List;
import br.com.financas.security.UsuarioAutenticado;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AlertaController {

    private final AlertaService alertaService;

    public AlertaController(AlertaService alertaService) {
        this.alertaService = alertaService;
    }

    @GetMapping("/alertas")
    public List<AlertaResponse> listar(@AuthenticationPrincipal Jwt jwt) {
        return alertaService.listar(UsuarioAutenticado.id(jwt));
    }
}
