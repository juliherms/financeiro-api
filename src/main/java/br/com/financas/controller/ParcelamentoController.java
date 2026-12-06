package br.com.financas.controller;

import br.com.financas.dto.request.ParcelamentoRequest;
import br.com.financas.dto.request.QuitacaoRequest;
import br.com.financas.dto.response.ParcelamentoDetalheResponse;
import br.com.financas.dto.response.ParcelamentoResponse;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.ParcelamentoService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/parcelamentos")
public class ParcelamentoController {

    private final ParcelamentoService parcelamentoService;

    public ParcelamentoController(ParcelamentoService parcelamentoService) {
        this.parcelamentoService = parcelamentoService;
    }

    @GetMapping
    public List<ParcelamentoResponse> listar(@AuthenticationPrincipal Jwt jwt) {
        return parcelamentoService.listar(UsuarioAutenticado.id(jwt));
    }

    @GetMapping("/{id}")
    public ParcelamentoDetalheResponse obter(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return parcelamentoService.obter(UsuarioAutenticado.id(jwt), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ParcelamentoDetalheResponse criar(@AuthenticationPrincipal Jwt jwt,
                                             @Valid @RequestBody ParcelamentoRequest request) {
        return parcelamentoService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PostMapping("/{id}/quitar")
    public ParcelamentoDetalheResponse quitar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                              @Valid @RequestBody QuitacaoRequest request) {
        return parcelamentoService.quitar(UsuarioAutenticado.id(jwt), id, request);
    }
}
