package br.com.financas.controller;

import br.com.financas.dto.response.ResumoMensalResponse;
import br.com.financas.dto.response.SerieMensalResponse;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.ResumoService;
import java.time.YearMonth;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ResumoController {

    private final ResumoService resumoService;

    public ResumoController(ResumoService resumoService) {
        this.resumoService = resumoService;
    }

    @GetMapping("/resumos/{competencia}")
    public ResumoMensalResponse resumo(@AuthenticationPrincipal Jwt jwt, @PathVariable YearMonth competencia) {
        return resumoService.obter(UsuarioAutenticado.id(jwt), competencia);
    }

    @GetMapping("/resumos")
    public List<SerieMensalResponse> serie(@AuthenticationPrincipal Jwt jwt,
                                           @RequestParam YearMonth de, @RequestParam YearMonth ate) {
        return resumoService.serie(UsuarioAutenticado.id(jwt), de, ate);
    }
}
