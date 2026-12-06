package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.financas.model.entity.Categoria;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.CategoriaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class AuthIntegrationTest extends AbstractApiTest {

    @Autowired CategoriaRepository categoriaRepository;
    @Autowired JwtDecoder jwtDecoder;

    @Test
    void registrarRetorna201SemExporSenhaENormalizaEmail() throws Exception {
        String email = emailUnico();
        mockMvc.perform(post("/api/v1/auth/registrar").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Ana", "email", email.toUpperCase(), "senha", "senha1234"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.senha").doesNotExist())
                .andExpect(jsonPath("$.senhaHash").doesNotExist());
    }

    @Test
    void registrarComEmailDuplicadoIgnorandoCaixaRetorna409() throws Exception {
        String email = emailUnico();
        registrar("Ana", email, "senha1234");

        mockMvc.perform(post("/api/v1/auth/registrar").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Outra", "email", email.toUpperCase(), "senha", "outra1234"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("EMAIL_JA_CADASTRADO"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void registrarComSenhaFracaOuCamposInvalidosRetorna400() throws Exception {
        for (String senha : List.of("abcdefgh", "12345678", "abc123")) {
            mockMvc.perform(post("/api/v1/auth/registrar").contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("nome", "Ana", "email", emailUnico(), "senha", senha))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].campo").value("senha"));
        }
        mockMvc.perform(post("/api/v1/auth/registrar").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "", "email", "invalido", "senha", "senha1234"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(2)));
    }

    @Test
    void loginRetornaTokenComClaimsEsperados() throws Exception {
        String email = emailUnico();
        JsonNode usuario = registrar("Ana", email, "senha1234");

        String corpo = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", "senha1234"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn().getResponse().getContentAsString();

        Jwt jwt = jwtDecoder.decode(objectMapper.readTree(corpo).get("accessToken").asText());
        assertThat(jwt.getSubject()).isEqualTo(usuario.get("id").asText());
        assertThat(jwt.<String>getClaim("email")).isEqualTo(email);
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
    }

    @Test
    void loginInvalidoRetorna401ComMensagemGenericaParaEmailInexistenteOuSenhaErrada() throws Exception {
        String email = emailUnico();
        registrar("Ana", email, "senha1234");

        String senhaErrada = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", "errada1234"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIAIS_INVALIDAS"))
                .andReturn().getResponse().getContentAsString();
        String emailInexistente = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", emailUnico(), "senha", "senha1234"))))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(senhaErrada).get("detail"))
                .isEqualTo(objectMapper.readTree(emailInexistente).get("detail"));
        assertThat(senhaErrada).contains("Credenciais inválidas");
    }

    @Test
    void meExigeTokenValido() throws Exception {
        String email = emailUnico();
        registrar("Ana", email, "senha1234");
        String token = login(email, "senha1234");

        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.nome").value("Ana"));

        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NAO_AUTENTICADO"));
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token + "x"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer lixo.total.aqui"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cadastroCriaCategoriasPadraoDoUsuario() throws Exception {
        JsonNode usuario = registrar("Ana", emailUnico(), "senha1234");

        List<Categoria> categorias = categoriaRepository.findByUsuarioId(usuario.get("id").asLong());

        assertThat(categorias).hasSize(20);
        assertThat(categorias).filteredOn(c -> c.getTipo() == TipoLancamento.DESPESA).hasSize(15);
        assertThat(categorias).filteredOn(c -> c.getTipo() == TipoLancamento.RECEITA).hasSize(5);
        assertThat(categorias).filteredOn(Categoria::isDivida).extracting(Categoria::getNome)
                .containsExactlyInAnyOrder("Empréstimo", "Financiamento");
        assertThat(categorias).allMatch(Categoria::isAtiva);
        assertThat(categorias).filteredOn(c -> c.getNome().equals("Salário"))
                .singleElement().satisfies(c -> assertThat(c.getNaturezaPadrao()).isEqualTo(Natureza.FIXA));
        assertThat(categorias).filteredOn(c -> c.getNome().equals("Alimentação"))
                .singleElement().satisfies(c -> {
                    assertThat(c.getNaturezaPadrao()).isEqualTo(Natureza.VARIAVEL);
                    assertThat(c.getNomeNormalizado()).isEqualTo("alimentação");
                });
    }

    @Test
    void configuracaoPadraoECriadaNoCadastro() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldoInicial").value(0.0))
                .andExpect(jsonPath("$.competenciaSaldoInicial").value(
                        java.time.YearMonth.now().toString()))
                .andExpect(jsonPath("$.mesesMediaVariaveis").value(3))
                .andExpect(jsonPath("$.horizonteProjecaoMeses").value(12))
                .andExpect(jsonPath("$.incluirReceitasVariaveisNaProjecao").value(false))
                .andExpect(jsonPath("$.ajusteOtimistaPercentual").value(10.0))
                .andExpect(jsonPath("$.ajustePessimistaPercentual").value(15.0))
                .andExpect(jsonPath("$.percentualAlertaOrcamento").value(80.0));
    }

    @Test
    void atualizarConfiguracaoPersisteEValidaFaixas() throws Exception {
        String token = novoUsuarioComToken();
        Map<String, Object> valido = new LinkedHashMap<>();
        valido.put("saldoInicial", -1500.55);
        valido.put("competenciaSaldoInicial", "2026-01");
        valido.put("mesesMediaVariaveis", 6);
        valido.put("horizonteProjecaoMeses", 24);
        valido.put("incluirReceitasVariaveisNaProjecao", true);
        valido.put("ajusteOtimistaPercentual", 20);
        valido.put("ajustePessimistaPercentual", 30.5);
        valido.put("percentualAlertaOrcamento", 90);

        mockMvc.perform(put("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(valido)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldoInicial").value(-1500.55))
                .andExpect(jsonPath("$.competenciaSaldoInicial").value("2026-01"));

        mockMvc.perform(get("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.saldoInicial").value(-1500.55))
                .andExpect(jsonPath("$.mesesMediaVariaveis").value(6))
                .andExpect(jsonPath("$.horizonteProjecaoMeses").value(24))
                .andExpect(jsonPath("$.incluirReceitasVariaveisNaProjecao").value(true))
                .andExpect(jsonPath("$.ajustePessimistaPercentual").value(30.5));

        Map<String, Object> invalido = new LinkedHashMap<>(valido);
        invalido.put("mesesMediaVariaveis", 13);
        invalido.put("horizonteProjecaoMeses", 25);
        invalido.put("ajusteOtimistaPercentual", 51);
        invalido.put("ajustePessimistaPercentual", 101);
        invalido.put("percentualAlertaOrcamento", 49);
        mockMvc.perform(put("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(invalido)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(5)));
    }

    @Test
    void configuracaoDeUmUsuarioNaoAfetaOutro() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("saldoInicial", 999);
        corpo.put("competenciaSaldoInicial", "2026-02");
        corpo.put("mesesMediaVariaveis", 2);
        corpo.put("horizonteProjecaoMeses", 6);
        corpo.put("incluirReceitasVariaveisNaProjecao", false);
        corpo.put("ajusteOtimistaPercentual", 5);
        corpo.put("ajustePessimistaPercentual", 5);
        corpo.put("percentualAlertaOrcamento", 70);
        mockMvc.perform(put("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/configuracao").header(HttpHeaders.AUTHORIZATION, tokenB))
                .andExpect(jsonPath("$.saldoInicial").value(0.0))
                .andExpect(jsonPath("$.mesesMediaVariaveis").value(3));
    }
}
