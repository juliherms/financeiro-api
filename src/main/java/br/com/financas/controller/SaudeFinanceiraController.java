package br.com.financas.controller;

import br.com.financas.dto.response.SaudeFinanceiraResponse;
import br.com.financas.service.SaudeFinanceiraService;
import java.time.YearMonth;
import br.com.financas.security.UsuarioAutenticado;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SaudeFinanceiraController {

    private final SaudeFinanceiraService saudeFinanceiraService;

    public SaudeFinanceiraController(SaudeFinanceiraService saudeFinanceiraService) {
        this.saudeFinanceiraService = saudeFinanceiraService;
    }

    /** Competência opcional (YYYY-MM); padrão: último mês fechado. */
    @GetMapping("/saude-financeira")
    public SaudeFinanceiraResponse obter(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(required = false) YearMonth competencia) {
        return saudeFinanceiraService.obter(UsuarioAutenticado.id(jwt), competencia);
    }
}
