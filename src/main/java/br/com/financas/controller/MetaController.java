package br.com.financas.controller;

import br.com.financas.dto.request.MetaRequest;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.service.MetaService;
import jakarta.validation.Valid;
import java.util.List;
import br.com.financas.security.UsuarioAutenticado;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/metas")
public class MetaController {

    private final MetaService metaService;

    public MetaController(MetaService metaService) {
        this.metaService = metaService;
    }

    @GetMapping
    public List<MetaResponse> listar(@AuthenticationPrincipal Jwt jwt) {
        return metaService.listar(UsuarioAutenticado.id(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MetaResponse criar(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MetaRequest request) {
        return metaService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PutMapping("/{id}")
    public MetaResponse atualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                  @Valid @RequestBody MetaRequest request) {
        return metaService.atualizar(UsuarioAutenticado.id(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remover(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        metaService.remover(UsuarioAutenticado.id(jwt), id);
    }
}
