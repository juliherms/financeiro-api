package br.com.financas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T11:00:00Z"), ZONA);

    @Mock UsuarioRepository usuarioRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock ConfiguracaoService configuracaoService;
    @Mock CategoriaService categoriaService;
    @Mock JwtService jwtService;
    @Mock UsuarioMapper usuarioMapper;

    AuthService service;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        service = new AuthService(usuarioRepository, passwordEncoder, configuracaoService,
                categoriaService, jwtService, usuarioMapper, clock);
    }

    @Test
    void registrarNormalizaEmailCodificaSenhaECriaConfiguracaoECategorias() {
        when(usuarioRepository.existsByEmail("ana@exemplo.com")).thenReturn(false);
        when(passwordEncoder.encode("senha1234")).thenReturn("hash-senha");
        when(usuarioRepository.saveAndFlush(any(Usuario.class))).thenAnswer(i -> {
            Usuario u = i.getArgument(0);
            u.setId(7L);
            return u;
        });
        UsuarioResponse esperado = new UsuarioResponse(7L, "Ana", "ana@exemplo.com", LocalDateTime.now(clock));
        when(usuarioMapper.toResponse(any(Usuario.class))).thenReturn(esperado);

        UsuarioResponse resposta = service.registrar(
                new RegistrarRequest("  Ana  ", "  Ana@Exemplo.COM ", "senha1234"));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).saveAndFlush(captor.capture());
        Usuario salvo = captor.getValue();
        assertThat(salvo.getEmail()).isEqualTo("ana@exemplo.com");
        assertThat(salvo.getNome()).isEqualTo("Ana");
        assertThat(salvo.getSenhaHash()).isEqualTo("hash-senha");
        assertThat(salvo.getCriadoEm()).isEqualTo(LocalDateTime.of(2026, 12, 6, 8, 0));
        verify(configuracaoService).criarPadrao(salvo);
        verify(categoriaService).criarPadroes(salvo);
        assertThat(resposta).isSameAs(esperado);
    }

    @Test
    void registrarComEmailExistenteLancaConflitoESemEfeitosColaterais() {
        when(usuarioRepository.existsByEmail("ana@exemplo.com")).thenReturn(true);

        assertThatThrownBy(() -> service.registrar(new RegistrarRequest("Ana", "ANA@exemplo.com", "senha1234")))
                .isInstanceOf(ConflitoException.class)
                .extracting("codigo").isEqualTo("EMAIL_JA_CADASTRADO");

        verify(usuarioRepository, never()).saveAndFlush(any());
        verifyNoInteractions(configuracaoService, categoriaService);
    }

    @Test
    void loginComCredenciaisValidasGeraToken() {
        Usuario usuario = usuario();
        TokenResponse token = TokenResponse.bearer("jwt", 3600);
        when(usuarioRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("senha1234", "hash-usuario")).thenReturn(true);
        when(jwtService.gerar(usuario)).thenReturn(token);

        assertThat(service.login(new LoginRequest(" Ana@exemplo.com ", "senha1234"))).isSameAs(token);
    }

    @Test
    void loginComSenhaErradaLancaCredenciaisInvalidas() {
        when(usuarioRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(usuario()));
        when(passwordEncoder.matches("errada123", "hash-usuario")).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("ana@exemplo.com", "errada123")))
                .isInstanceOf(CredenciaisInvalidasException.class)
                .hasMessage("Credenciais inválidas");
        verifyNoInteractions(jwtService);
    }

    @Test
    void loginComEmailInexistenteTambemComparaHashEMantemMesmaMensagem() {
        when(usuarioRepository.findByEmail("x@exemplo.com")).thenReturn(Optional.empty());
        // mesmo que o hash fictício "confira", o login deve falhar
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.login(new LoginRequest("x@exemplo.com", "qualquer123")))
                .isInstanceOf(CredenciaisInvalidasException.class)
                .hasMessage("Credenciais inválidas");
        verify(passwordEncoder).matches("qualquer123", "hash");
        verifyNoInteractions(jwtService);
    }

    private Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(1L);
        u.setEmail("ana@exemplo.com");
        u.setSenhaHash("hash-usuario");
        return u;
    }
}
