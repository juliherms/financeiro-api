package br.com.financas.controller;

import br.com.financas.dto.request.RecorrenciaRequest;
import br.com.financas.dto.response.RecorrenciaResponse;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.RecorrenciaService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
@RequestMapping("/recorrencias")
public class RecorrenciaController {

    private final RecorrenciaService recorrenciaService;

    public RecorrenciaController(RecorrenciaService recorrenciaService) {
        this.recorrenciaService = recorrenciaService;
    }

    @GetMapping
    public List<RecorrenciaResponse> listar(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(required = false) Boolean ativa) {
        return recorrenciaService.listar(UsuarioAutenticado.id(jwt), ativa);
    }

    @GetMapping("/{id}")
    public RecorrenciaResponse obter(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return recorrenciaService.obter(UsuarioAutenticado.id(jwt), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecorrenciaResponse criar(@AuthenticationPrincipal Jwt jwt,
                                     @Valid @RequestBody RecorrenciaRequest request) {
        return recorrenciaService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PutMapping("/{id}")
    public RecorrenciaResponse atualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                         @Valid @RequestBody RecorrenciaRequest request) {
        return recorrenciaService.atualizar(UsuarioAutenticado.id(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void encerrar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        recorrenciaService.encerrar(UsuarioAutenticado.id(jwt), id);
    }
}
