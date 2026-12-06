package br.com.financas.controller;

import br.com.financas.dto.request.ConfiguracaoRequest;
import br.com.financas.dto.response.ConfiguracaoResponse;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.ConfiguracaoService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/configuracao")
public class ConfiguracaoController {

    private final ConfiguracaoService configuracaoService;

    public ConfiguracaoController(ConfiguracaoService configuracaoService) {
        this.configuracaoService = configuracaoService;
    }

    @GetMapping
    public ConfiguracaoResponse obter(@AuthenticationPrincipal Jwt jwt) {
        return configuracaoService.obter(UsuarioAutenticado.id(jwt));
    }

    @PutMapping
    public ConfiguracaoResponse atualizar(@AuthenticationPrincipal Jwt jwt,
                                          @Valid @RequestBody ConfiguracaoRequest request) {
        return configuracaoService.atualizar(UsuarioAutenticado.id(jwt), request);
    }
}
