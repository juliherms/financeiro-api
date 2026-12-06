package br.com.financas.integration;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class CategoriaIntegrationTest extends AbstractApiTest {

    private static Map<String, Object> corpo(String nome, String tipo, String natureza) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", nome);
        m.put("tipo", tipo);
        m.put("naturezaPadrao", natureza);
        return m;
    }

    @Test
    void listaCategoriasDoUsuarioComFiltros() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(20)));
        mockMvc.perform(get("/api/v1/categorias?tipo=RECEITA").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[*].tipo").value(everyItem(is("RECEITA"))));
        mockMvc.perform(get("/api/v1/categorias?tipo=DESPESA&ativa=true").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(15)));
        mockMvc.perform(get("/api/v1/categorias?ativa=false").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/v1/categorias?tipo=QUALQUER").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/categorias"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void criaCategoriaERejeitaDuplicadaNoMesmoTipoIgnorandoCaixa() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo("Pet", "DESPESA", "VARIAVEL"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.nome").value("Pet"))
                .andExpect(jsonPath("$.divida").value(false))
                .andExpect(jsonPath("$.ativa").value(true));

        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo(" PET ", "DESPESA", "FIXA"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_DUPLICADA"));

        // mesmo nome em outro tipo é permitido (unicidade é por usuário + tipo)
        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo("pet", "RECEITA", "VARIAVEL"))))
                .andExpect(status().isCreated());

        // duplicata de categoria padrão
        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo("aluguel", "DESPESA", "FIXA"))))
                .andExpect(status().isConflict());
    }

    @Test
    void mesmoNomeEmUsuariosDiferentesNaoConflita() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        for (String token : new String[]{tokenA, tokenB}) {
            mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(corpo("Viagens", "DESPESA", "VARIAVEL"))))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void criarValidaCampos() throws Exception {
        String token = novoUsuarioComToken();
        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", " "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(3)));
        mockMvc.perform(post("/api/v1/categorias").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo("x".repeat(61), "DESPESA", "FIXA"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("nome"));
    }

    @Test
    void atualizaNomeNaturezaEDividaMantendoTipo() throws Exception {
        String token = novoUsuarioComToken();
        long id = categoriaId(token, "Lazer");

        mockMvc.perform(put("/api/v1/categorias/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Diversão", "naturezaPadrao", "FIXA", "divida", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Diversão"))
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.naturezaPadrao").value("FIXA"))
                .andExpect(jsonPath("$.divida").value(true));

        // renomear para o nome de outra categoria do mesmo tipo → 409
        mockMvc.perform(put("/api/v1/categorias/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "ALUGUEL", "naturezaPadrao", "FIXA", "divida", false))))
                .andExpect(status().isConflict());

        // manter o próprio nome (outra caixa) é permitido
        mockMvc.perform(put("/api/v1/categorias/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "DIVERSÃO", "naturezaPadrao", "VARIAVEL", "divida", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("DIVERSÃO"));
    }

    @Test
    void desativaEReativaCategoria() throws Exception {
        String token = novoUsuarioComToken();
        long id = categoriaId(token, "Academia");

        mockMvc.perform(patch("/api/v1/categorias/" + id + "/desativar").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/categorias?ativa=false").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nome").value("Academia"));
        mockMvc.perform(get("/api/v1/categorias?ativa=true").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(19)));

        mockMvc.perform(patch("/api/v1/categorias/" + id + "/ativar").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/categorias?ativa=false").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void categoriaDeOutroUsuarioRetorna404() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        long idDeA = categoriaId(tokenA, "Energia");

        mockMvc.perform(put("/api/v1/categorias/" + idDeA).header(HttpHeaders.AUTHORIZATION, tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Hackeada", "naturezaPadrao", "FIXA", "divida", false))))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/categorias/" + idDeA + "/desativar").header(HttpHeaders.AUTHORIZATION, tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/categorias/" + idDeA + "/ativar").header(HttpHeaders.AUTHORIZATION, tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/categorias/99999999/desativar").header(HttpHeaders.AUTHORIZATION, tokenB))
                .andExpect(status().isNotFound());

        // a categoria de A permanece intacta
        mockMvc.perform(get("/api/v1/categorias?ativa=false").header(HttpHeaders.AUTHORIZATION, tokenA))
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
