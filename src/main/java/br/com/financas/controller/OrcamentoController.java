package br.com.financas.controller;

import br.com.financas.dto.request.OrcamentoRequest;
import br.com.financas.dto.response.OrcamentoResponse;
import br.com.financas.service.OrcamentoService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orcamentos")
public class OrcamentoController {

    private final OrcamentoService orcamentoService;

    public OrcamentoController(OrcamentoService orcamentoService) {
        this.orcamentoService = orcamentoService;
    }

    @GetMapping
    public List<OrcamentoResponse> listar(@AuthenticationPrincipal Jwt jwt,
                                          @RequestParam(required = false) Long categoriaId) {
        return orcamentoService.listar(UsuarioAutenticado.id(jwt), categoriaId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrcamentoResponse criar(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OrcamentoRequest request) {
        return orcamentoService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PutMapping("/{id}")
    public OrcamentoResponse atualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                       @Valid @RequestBody OrcamentoRequest request) {
        return orcamentoService.atualizar(UsuarioAutenticado.id(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remover(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        orcamentoService.remover(UsuarioAutenticado.id(jwt), id);
    }
}
