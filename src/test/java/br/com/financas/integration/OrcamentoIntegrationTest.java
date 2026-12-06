package br.com.financas.integration;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class OrcamentoIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private Map<String, Object> corpo(long categoriaId, Object limite, String inicio) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("categoriaId", categoriaId);
        m.put("valorLimite", limite);
        m.put("competenciaInicio", inicio);
        return m;
    }

    private long criar(String token, long categoriaId, Object limite, String inicio) throws Exception {
        String resposta = mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(categoriaId, limite, inicio))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta).get("id").asLong();
    }

    private void gasto(String token, String categoria, int valor, String data) throws Exception {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("descricao", "Gasto");
        l.put("valor", valor);
        l.put("data", data);
        l.put("categoriaId", categoriaId(token, categoria));
        criarLancamento(token, l);
    }

    // ---------- CRUD ----------

    @Test
    void criaListaAtualizaERemoveOrcamento() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");

        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 1500.5, "2026-01"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoriaNome").value("Alimentação"))
                .andExpect(jsonPath("$.valorLimite").value(1500.5))
                .andExpect(jsonPath("$.competenciaInicio").value("2026-01"));

        mockMvc.perform(get("/api/v1/orcamentos").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        long id = criar(token, alimentacao, 1800, "2026-06");
        mockMvc.perform(put("/api/v1/orcamentos/" + id).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 2000, "2026-07"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorLimite").value(2000.0))
                .andExpect(jsonPath("$.competenciaInicio").value("2026-07"));

        mockMvc.perform(get("/api/v1/orcamentos?categoriaId=" + alimentacao).header(AUTH, token))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].competenciaInicio").value("2026-07"));
        mockMvc.perform(get("/api/v1/orcamentos?categoriaId=" + categoriaId(token, "Lazer")).header(AUTH, token))
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(delete("/api/v1/orcamentos/" + id).header(AUTH, token)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/orcamentos").header(AUTH, token)).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void validacaoDeCamposRetorna400() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");

        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 0, "2026-01"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 10.123, "2026-01"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("valorLimite", 100))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(2)));
    }

    @Test
    void categoriaDeReceitaRetorna422() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(token, "Salário"), 100, "2026-01"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_NAO_DESPESA"));
    }

    @Test
    void categoriaInativaRetorna422() throws Exception {
        String token = novoUsuarioComToken();
        long lazer = categoriaId(token, "Lazer");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/categorias/" + lazer + "/desativar").header(AUTH, token))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(lazer, 100, "2026-01"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_INATIVA"));
    }

    @Test
    void mesmaCategoriaECompetenciaRetorna409MasInicioDiferenteEPermitido() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");
        criar(token, alimentacao, 1000, "2026-01");

        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 900, "2026-01"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORCAMENTO_DUPLICADO"));
        criar(token, alimentacao, 900, "2026-02");
    }

    @Test
    void atualizarParaOutroOrcamentoJaExistenteRetorna409() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");
        criar(token, alimentacao, 1000, "2026-01");
        long segundo = criar(token, alimentacao, 900, "2026-02");

        mockMvc.perform(put("/api/v1/orcamentos/" + segundo).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 900, "2026-01"))))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/v1/orcamentos/" + segundo).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(alimentacao, 800, "2026-02"))))
                .andExpect(status().isOk());
    }

    @Test
    void recursoDeOutroUsuarioRetorna404() throws Exception {
        String dono = novoUsuarioComToken();
        String outro = novoUsuarioComToken();
        long id = criar(dono, categoriaId(dono, "Alimentação"), 1000, "2026-01");

        mockMvc.perform(put("/api/v1/orcamentos/" + id).header(AUTH, outro).contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(outro, "Alimentação"), 500, "2026-01"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/orcamentos/" + id).header(AUTH, outro)).andExpect(status().isNotFound());
        // Categoria de outro usuário também é 404.
        mockMvc.perform(post("/api/v1/orcamentos").header(AUTH, outro).contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(dono, "Alimentação"), 500, "2026-03"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/orcamentos").header(AUTH, outro)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mockMvc.perform(get("/api/v1/orcamentos")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/orcamentos").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- situação no resumo (RF27/RF34/RF35) ----------

    @Test
    void resumoMostraSituacaoDoOrcamentoVigenteEmCadaMes() throws Exception {
        String token = novoUsuarioComToken();
        definirSaldoInicial(token, 0, YearMonth.of(2025, 1));
        long alimentacao = categoriaId(token, "Alimentação");
        criar(token, alimentacao, 1000, "2025-01");
        criar(token, alimentacao, 500, "2025-03");  // substitui o anterior a partir de março
        gasto(token, "Alimentação", 450, "2025-02-10");
        gasto(token, "Alimentação", 450, "2025-03-10");
        gasto(token, "Alimentação", 100, "2025-04-10");

        // Fevereiro: vigente é 1000 → 45% DENTRO.
        mockMvc.perform(get("/api/v1/resumos/2025-02").header(AUTH, token))
                .andExpect(jsonPath("$.orcamentos", hasSize(1)))
                .andExpect(jsonPath("$.orcamentos[0].nome").value("Alimentação"))
                .andExpect(jsonPath("$.orcamentos[0].limite").value(1000.0))
                .andExpect(jsonPath("$.orcamentos[0].gasto").value(450.0))
                .andExpect(jsonPath("$.orcamentos[0].percentualUsado").value(45.0))
                .andExpect(jsonPath("$.orcamentos[0].situacao").value("DENTRO"));
        // Março: vigente é 500 → 90% ATENCAO.
        mockMvc.perform(get("/api/v1/resumos/2025-03").header(AUTH, token))
                .andExpect(jsonPath("$.orcamentos[0].limite").value(500.0))
                .andExpect(jsonPath("$.orcamentos[0].percentualUsado").value(90.0))
                .andExpect(jsonPath("$.orcamentos[0].situacao").value("ATENCAO"));
        // Abril: o orçamento de março continua vigente → 20% DENTRO.
        mockMvc.perform(get("/api/v1/resumos/2025-04").header(AUTH, token))
                .andExpect(jsonPath("$.orcamentos[0].limite").value(500.0))
                .andExpect(jsonPath("$.orcamentos[0].situacao").value("DENTRO"));
        // Antes do primeiro orçamento não há situação.
        mockMvc.perform(get("/api/v1/resumos/2024-12").header(AUTH, token))
                .andExpect(jsonPath("$.orcamentos", hasSize(0)));
    }

    @Test
    void gastoIgualOuAcimaDoLimiteEstouraEMesSemGastoAindaApareceComoDentro() throws Exception {
        String token = novoUsuarioComToken();
        definirSaldoInicial(token, 0, YearMonth.of(2025, 1));
        criar(token, categoriaId(token, "Alimentação"), 300, "2025-01");
        criar(token, categoriaId(token, "Lazer"), 200, "2025-01");
        gasto(token, "Alimentação", 300, "2025-01-10");

        mockMvc.perform(get("/api/v1/resumos/2025-01").header(AUTH, token))
                .andExpect(jsonPath("$.orcamentos", hasSize(2)))
                .andExpect(jsonPath("$.orcamentos[0].nome").value("Alimentação"))
                .andExpect(jsonPath("$.orcamentos[0].percentualUsado").value(100.0))
                .andExpect(jsonPath("$.orcamentos[0].situacao").value("ESTOURADO"))
                .andExpect(jsonPath("$.orcamentos[1].nome").value("Lazer"))
                .andExpect(jsonPath("$.orcamentos[1].gasto").value(0.0))
                .andExpect(jsonPath("$.orcamentos[1].situacao").value("DENTRO"));
    }
}
