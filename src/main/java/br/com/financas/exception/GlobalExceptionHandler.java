package br.com.financas.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Converte exceções em ProblemDetail (RFC 9457). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String BASE_TYPE = "https://api.financas.local/erros/";

    public record ErroCampo(String campo, String mensagem) {
    }

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public ProblemDetail naoEncontrado(RecursoNaoEncontradoException ex, HttpServletRequest req) {
        return problema(HttpStatus.NOT_FOUND, "nao-encontrado", "Recurso não encontrado",
                ex.getMessage(), "RECURSO_NAO_ENCONTRADO", req);
    }

    @ExceptionHandler(RegraNegocioException.class)
    public ProblemDetail regraNegocio(RegraNegocioException ex, HttpServletRequest req) {
        return problema(HttpStatus.UNPROCESSABLE_ENTITY, "regra-negocio", "Regra de negócio violada",
                ex.getMessage(), ex.getCodigo(), req);
    }

    @ExceptionHandler(ConflitoException.class)
    public ProblemDetail conflito(ConflitoException ex, HttpServletRequest req) {
        return problema(HttpStatus.CONFLICT, "conflito", "Conflito de dados",
                ex.getMessage(), ex.getCodigo(), req);
    }

    @ExceptionHandler(CredenciaisInvalidasException.class)
    public ProblemDetail credenciaisInvalidas(CredenciaisInvalidasException ex, HttpServletRequest req) {
        return problema(HttpStatus.UNAUTHORIZED, "nao-autenticado", "Não autenticado",
                ex.getMessage(), "CREDENCIAIS_INVALIDAS", req);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integridade(DataIntegrityViolationException ex, HttpServletRequest req) {
        log.warn("Violação de integridade: {}", ex.getMostSpecificCause().getMessage());
        return problema(HttpStatus.CONFLICT, "conflito", "Conflito de dados",
                "A operação viola uma restrição de integridade dos dados.", "VIOLACAO_INTEGRIDADE", req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validacao(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<ErroCampo> erros = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new ErroCampo(e.getField(), e.getDefaultMessage()))
                .toList();
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "validacao", "Dados inválidos",
                "Um ou mais campos são inválidos.", "VALIDACAO", req);
        pd.setProperty("errors", erros);
        return pd;
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ProblemDetail validacaoParametros(HandlerMethodValidationException ex, HttpServletRequest req) {
        List<ErroCampo> erros = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> new ErroCampo(r.getMethodParameter().getParameterName(), e.getDefaultMessage())))
                .toList();
        ProblemDetail pd = problema(HttpStatus.BAD_REQUEST, "validacao", "Dados inválidos",
                "Um ou mais parâmetros são inválidos.", "VALIDACAO", req);
        pd.setProperty("errors", erros);
        return pd;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ProblemDetail requisicaoInvalida(Exception ex, HttpServletRequest req) {
        return problema(HttpStatus.BAD_REQUEST, "requisicao-invalida", "Requisição inválida",
                "A requisição está malformada ou possui parâmetros inválidos.", "REQUISICAO_INVALIDA", req);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail inesperado(Exception ex, HttpServletRequest req) {
        log.error("Erro inesperado em {}", req.getRequestURI(), ex);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "erro-interno", "Erro interno",
                "Ocorreu um erro inesperado.", "ERRO_INTERNO", req);
    }

    private ProblemDetail problema(HttpStatus status, String tipo, String titulo, String detalhe,
                                   String codigo, HttpServletRequest req) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detalhe);
        pd.setType(URI.create(BASE_TYPE + tipo));
        pd.setTitle(titulo);
        pd.setInstance(URI.create(req.getRequestURI()));
        pd.setProperty("codigo", codigo);
        return pd;
    }
}
