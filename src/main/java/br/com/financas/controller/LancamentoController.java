package br.com.financas.controller;

import br.com.financas.dto.request.EfetivarRequest;
import br.com.financas.dto.request.LancamentoFiltro;
import br.com.financas.dto.request.LancamentoRequest;
import br.com.financas.dto.response.LancamentoResponse;
import br.com.financas.dto.response.PaginaResponse;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.security.UsuarioAutenticado;
import br.com.financas.service.LancamentoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.YearMonth;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/lancamentos")
public class LancamentoController {

    private final LancamentoService lancamentoService;

    public LancamentoController(LancamentoService lancamentoService) {
        this.lancamentoService = lancamentoService;
    }

    @GetMapping
    public PaginaResponse<LancamentoResponse> listar(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) YearMonth competencia,
            @RequestParam(required = false) TipoLancamento tipo,
            @RequestParam(required = false) Natureza natureza,
            @RequestParam(required = false) Long categoriaId,
            @RequestParam(required = false) StatusLancamento status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        LancamentoFiltro filtro = new LancamentoFiltro(competencia, tipo, natureza, categoriaId, status);
        return lancamentoService.listar(UsuarioAutenticado.id(jwt), filtro, page, size);
    }

    @GetMapping("/{id}")
    public LancamentoResponse obter(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return lancamentoService.obter(UsuarioAutenticado.id(jwt), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LancamentoResponse criar(@AuthenticationPrincipal Jwt jwt,
                                    @Valid @RequestBody LancamentoRequest request) {
        return lancamentoService.criar(UsuarioAutenticado.id(jwt), request);
    }

    @PutMapping("/{id}")
    public LancamentoResponse atualizar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                        @Valid @RequestBody LancamentoRequest request) {
        return lancamentoService.atualizar(UsuarioAutenticado.id(jwt), id, request);
    }

    @PatchMapping("/{id}/efetivar")
    public LancamentoResponse efetivar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                       @Valid @RequestBody(required = false) EfetivarRequest ajustes) {
        return lancamentoService.efetivar(UsuarioAutenticado.id(jwt), id, ajustes);
    }

    @PatchMapping("/{id}/cancelar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        lancamentoService.cancelar(UsuarioAutenticado.id(jwt), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        lancamentoService.excluir(UsuarioAutenticado.id(jwt), id);
    }
}
