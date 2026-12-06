package br.com.financas.service;

import br.com.financas.dto.request.LoginRequest;
import br.com.financas.dto.request.RegistrarRequest;
import br.com.financas.dto.response.TokenResponse;
import br.com.financas.dto.response.UsuarioResponse;
import br.com.financas.exception.ConflitoException;
import br.com.financas.exception.CredenciaisInvalidasException;
import br.com.financas.mapper.UsuarioMapper;
import br.com.financas.model.entity.Usuario;
import br.com.financas.repository.UsuarioRepository;
import br.com.financas.security.JwtService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final ConfiguracaoService configuracaoService;
    private final CategoriaService categoriaService;
    private final JwtService jwtService;
    private final UsuarioMapper usuarioMapper;
    private final Clock clock;

    /** Hash descartável: iguala o custo do login quando o e-mail não existe (evita enumeração por tempo). */
    private final String hashFicticio;

    public AuthService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                       ConfiguracaoService configuracaoService, CategoriaService categoriaService,
                       JwtService jwtService, UsuarioMapper usuarioMapper, Clock clock) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.configuracaoService = configuracaoService;
        this.categoriaService = categoriaService;
        this.jwtService = jwtService;
        this.usuarioMapper = usuarioMapper;
        this.clock = clock;
        this.hashFicticio = passwordEncoder.encode("senha-ficticia-" + System.nanoTime());
    }

    /** RF01, RF03, RF04. */
    @Transactional
    public UsuarioResponse registrar(RegistrarRequest request) {
        String email = normalizarEmail(request.email());
        if (usuarioRepository.existsByEmail(email)) {
            throw new ConflitoException("EMAIL_JA_CADASTRADO", "E-mail já cadastrado.");
        }
        Usuario usuario = new Usuario();
        usuario.setNome(request.nome().trim());
        usuario.setEmail(email);
        usuario.setSenhaHash(passwordEncoder.encode(request.senha()));
        usuario.setCriadoEm(LocalDateTime.now(clock));
        usuario = usuarioRepository.saveAndFlush(usuario);

        configuracaoService.criarPadrao(usuario);
        categoriaService.criarPadroes(usuario);
        return usuarioMapper.toResponse(usuario);
    }

    /** RF02. */
    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Usuario usuario = usuarioRepository.findByEmail(normalizarEmail(request.email())).orElse(null);
        String hash = usuario != null ? usuario.getSenhaHash() : hashFicticio;
        boolean senhaConfere = passwordEncoder.matches(request.senha(), hash);
        if (usuario == null || !senhaConfere) {
            throw new CredenciaisInvalidasException();
        }
        return jwtService.gerar(usuario);
    }

    private static String normalizarEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
