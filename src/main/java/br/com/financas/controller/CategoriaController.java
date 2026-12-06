package br.com.financas.controller;

import br.com.financas.dto.request.CategoriaAtualizarRequest;
import br.com.financas.dto.request.CategoriaCriarRequest;
import br.com.financas.dto.response.CategoriaResponse;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.CategoriaService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/categorias")
public class CategoriaController {

    private final CategoriaService categoriaService;

    public CategoriaController(CategoriaService categoriaService) {
        this.categoriaService = categoriaService;
    }

    @GetMapping
    public List<CategoriaResponse> listar(@AuthenticationPrincipal Jwt jwt,
                                          @RequestParam(required = false) TipoLancamento tipo,
                                          @RequestParam(required = false) Boolean ativa) {
        return categoriaService.listar(UsuarioAutenticado.id(jwt), tipo, ativa);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoriaResponse criar(@AuthenticationPrincipal Jwt jwt,
                                   @Valid @RequestBody CategoriaCriarRequest request) {
        return categoriaService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PutMapping("/{id}")
    public CategoriaResponse atualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                       @Valid @RequestBody CategoriaAtualizarRequest request) {
        return categoriaService.atualizar(UsuarioAutenticado.id(jwt), id, request);
    }

    @PatchMapping("/{id}/desativar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desativar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        categoriaService.desativar(UsuarioAutenticado.id(jwt), id);
    }

    @PatchMapping("/{id}/ativar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ativar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        categoriaService.ativar(UsuarioAutenticado.id(jwt), id);
    }
}
