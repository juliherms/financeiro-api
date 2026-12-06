package br.com.financas.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class AbstractApiTest {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;

    protected String json(Object corpo) throws Exception {
        return objectMapper.writeValueAsString(corpo);
    }

    protected String emailUnico() {
        return "user-" + UUID.randomUUID() + "@exemplo.com";
    }

    protected JsonNode registrar(String nome, String email, String senha) throws Exception {
        String corpo = mockMvc.perform(post("/api/v1/auth/registrar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", nome, "email", email, "senha", senha))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(corpo);
    }

    protected String login(String email, String senha) throws Exception {
        String corpo = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", senha))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(corpo).get("accessToken").asText();
    }

    /** Registra um usuário novo e devolve seu token Bearer pronto para uso no header. */
    protected String novoUsuarioComToken() throws Exception {
        String email = emailUnico();
        registrar("Usuário Teste", email, "senha1234");
        return "Bearer " + login(email, "senha1234");
    }

    /** Busca o id de uma categoria do usuário (identificado pelo header Authorization) pelo nome. */
    protected long categoriaId(String authorization, String nome) throws Exception {
        String corpo = mockMvc.perform(get("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (JsonNode c : objectMapper.readTree(corpo)) {
            if (c.get("nome").asText().equals(nome)) {
                return c.get("id").asLong();
            }
        }
        throw new AssertionError("Categoria não encontrada: " + nome);
    }

    /** Cria um lançamento (espera 201) e devolve o JSON de resposta. */
    protected JsonNode criarLancamento(String authorization, Map<String, Object> corpo) throws Exception {
        String resposta = mockMvc.perform(post("/api/v1/lancamentos")
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    /** Lista lançamentos (espera 200) com a query string informada, ex.: "competencia=2026-12". */
    protected JsonNode listarLancamentos(String authorization, String query) throws Exception {
        String resposta = mockMvc.perform(get("/api/v1/lancamentos?" + query + "&size=100")
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    /** Atualiza a configuração do usuário mantendo os demais campos nos valores padrão do PRD. */
    protected void definirSaldoInicial(String authorization, double saldoInicial, java.time.YearMonth competencia)
            throws Exception {
        Map<String, Object> c = new java.util.LinkedHashMap<>();
        c.put("saldoInicial", saldoInicial);
        c.put("competenciaSaldoInicial", competencia.toString());
        c.put("mesesMediaVariaveis", 3);
        c.put("horizonteProjecaoMeses", 12);
        c.put("incluirReceitasVariaveisNaProjecao", false);
        c.put("ajusteOtimistaPercentual", 10);
        c.put("ajustePessimistaPercentual", 15);
        c.put("percentualAlertaOrcamento", 80);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/configuracao")
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(json(c)))
                .andExpect(status().isOk());
    }
}
