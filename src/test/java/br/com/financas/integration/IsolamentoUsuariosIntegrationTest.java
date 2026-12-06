package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** RN04: um usuário nunca enxerga nem altera recursos de outro (sempre 404, nunca 403). */
class IsolamentoUsuariosIntegrationTest extends AbstractApiTest {

    private static final String BASE = "/api/v1";

    @Test
    void usuarioBNaoAcessaNemAlteraRecursosDoUsuarioA() throws Exception {
        String a = novoUsuarioComToken();
        String b = novoUsuarioComToken();
        YearMonth mes = YearMonth.now();
        long moradiaA = categoriaId(a, "Aluguel");
        long salarioA = categoriaId(a, "Salário");

        long lancamento = criarLancamento(a, Map.of("descricao", "Aluguel", "valor", 1000.00,
                "data", mes.atDay(5).toString(), "categoriaId", moradiaA)).get("id").asLong();
        long categoriaNovaA = id(a, post(BASE + "/categorias"), Map.of("nome", "Só do A", "tipo", "DESPESA",
                "naturezaPadrao", "VARIAVEL"));
        long recorrencia = id(a, post(BASE + "/recorrencias"), Map.of("descricao", "Salário", "categoriaId", salarioA,
                "valor", 5000.00, "diaVencimento", 5, "competenciaInicio", mes.toString()));
        long parcelamento = id(a, post(BASE + "/parcelamentos"), Map.of("descricao", "TV", "categoriaId", moradiaA,
                "valorParcela", 100.00, "totalParcelas", 3, "dataPrimeiraParcela", mes.atDay(10).toString()));
        long orcamento = id(a, post(BASE + "/orcamentos"), Map.of("categoriaId", moradiaA, "valorLimite", 1500.00,
                "competenciaInicio", mes.toString()));
        long meta = id(a, post(BASE + "/metas"), Map.of("nome", "Poupar", "tipo", "TAXA_POUPANCA",
                "percentualAlvo", 20));

        // Leitura / alteração por id → 404 para B
        naoEncontrado(b, get(BASE + "/lancamentos/" + lancamento));
        naoEncontrado(b, put(BASE + "/lancamentos/" + lancamento), Map.of("descricao", "x", "valor", 1,
                "data", mes.atDay(1).toString(), "categoriaId", categoriaId(b, "Aluguel")));
        naoEncontrado(b, patch(BASE + "/lancamentos/" + lancamento + "/efetivar"), Map.of());
        naoEncontrado(b, patch(BASE + "/lancamentos/" + lancamento + "/cancelar"));
        naoEncontrado(b, delete(BASE + "/lancamentos/" + lancamento));
        naoEncontrado(b, put(BASE + "/categorias/" + categoriaNovaA), Map.of("nome", "x",
                "naturezaPadrao", "FIXA", "divida", false));
        naoEncontrado(b, patch(BASE + "/categorias/" + categoriaNovaA + "/desativar"));
        naoEncontrado(b, get(BASE + "/recorrencias/" + recorrencia));
        naoEncontrado(b, delete(BASE + "/recorrencias/" + recorrencia));
        naoEncontrado(b, get(BASE + "/parcelamentos/" + parcelamento));
        naoEncontrado(b, post(BASE + "/parcelamentos/" + parcelamento + "/quitar"),
                Map.of("data", mes.atDay(1).toString()));
        naoEncontrado(b, put(BASE + "/orcamentos/" + orcamento), Map.of("categoriaId", categoriaId(b, "Aluguel"),
                "valorLimite", 1, "competenciaInicio", mes.toString()));
        naoEncontrado(b, delete(BASE + "/orcamentos/" + orcamento));
        naoEncontrado(b, put(BASE + "/metas/" + meta), Map.of("nome", "x", "tipo", "TAXA_POUPANCA",
                "percentualAlvo", 10));
        naoEncontrado(b, delete(BASE + "/metas/" + meta));

        // B não pode usar categoria de A
        naoEncontrado(b, post(BASE + "/lancamentos"), Map.of("descricao", "x", "valor", 1,
                "data", mes.atDay(1).toString(), "categoriaId", categoriaNovaA));

        // Listagens de B não contêm nada de A
        assertThat(listar(b, "/lancamentos?size=100").get("conteudo")).isEmpty();
        assertThat(listar(b, "/recorrencias")).isEmpty();
        assertThat(listar(b, "/parcelamentos")).isEmpty();
        assertThat(listar(b, "/orcamentos")).isEmpty();
        assertThat(listar(b, "/metas")).isEmpty();
        assertThat(nomes(listar(b, "/categorias"))).doesNotContain("Só do A");

        // Cálculos de B ignoram os dados de A
        JsonNode resumoB = listar(b, "/resumos/" + mes);
        assertThat(resumoB.get("despesas").get("total").decimalValue()).isEqualByComparingTo("0");
        assertThat(resumoB.get("receitas").get("total").decimalValue()).isEqualByComparingTo("0");

        // Os dados de A seguem intactos
        assertThat(listar(a, "/lancamentos/" + lancamento).get("descricao").asText()).isEqualTo("Aluguel");
        assertThat(listar(a, "/parcelamentos/" + parcelamento).get("parcelamento").get("id").asLong()).isEqualTo(parcelamento);
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mockMvc.perform(get(BASE + "/lancamentos")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/me")).andExpect(status().isUnauthorized());
    }

    private long id(String auth, MockHttpServletRequestBuilder req, Map<String, Object> corpo) throws Exception {
        String r = mockMvc.perform(req.header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        JsonNode j = objectMapper.readTree(r);
        return (j.has("parcelamento") ? j.get("parcelamento") : j).get("id").asLong();
    }

    private void naoEncontrado(String auth, MockHttpServletRequestBuilder req) throws Exception {
        naoEncontrado(auth, req, null);
    }

    private void naoEncontrado(String auth, MockHttpServletRequestBuilder req, Map<String, Object> corpo)
            throws Exception {
        req.header(HttpHeaders.AUTHORIZATION, auth);
        if (corpo != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json(corpo));
        }
        ResultActions r = mockMvc.perform(req);
        r.andExpect(status().isNotFound());
    }

    private JsonNode listar(String auth, String caminho) throws Exception {
        String r = mockMvc.perform(get(BASE + caminho).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(r);
    }

    private java.util.List<String> nomes(JsonNode array) {
        java.util.List<String> n = new java.util.ArrayList<>();
        array.forEach(c -> n.add(c.get("nome").asText()));
        return n;
    }
}
