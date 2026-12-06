package br.com.financas.controller;

import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.ProjecaoService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProjecaoController {

    private final ProjecaoService projecaoService;

    public ProjecaoController(ProjecaoService projecaoService) {
        this.projecaoService = projecaoService;
    }

    /** Projeção a partir do mês corrente; {@code meses} (1–24) assume o horizonte da configuração. */
    @GetMapping("/projecoes")
    public ProjecaoResponse projetar(@AuthenticationPrincipal Jwt jwt,
                                     @RequestParam(required = false)
                                     @Min(value = 1, message = "meses deve ser no mínimo 1")
                                     @Max(value = 24, message = "meses deve ser no máximo 24") Integer meses) {
        return projecaoService.projetar(UsuarioAutenticado.id(jwt), meses);
    }
}
