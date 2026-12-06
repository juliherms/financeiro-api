package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class LancamentoIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private Map<String, Object> corpo(long categoriaId, String descricao, Object valor, LocalDate data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("descricao", descricao);
        m.put("valor", valor);
        m.put("data", data.toString());
        m.put("categoriaId", categoriaId);
        return m;
    }

    // ---------- criação ----------

    @Test
    void criarDespesaPassadaHerdaTipoNaturezaECompetenciaEFicaRealizada() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");
        LocalDate data = LocalDate.now().minusDays(40);

        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(alimentacao, "Mercado", 245.9, data))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.natureza").value("VARIAVEL"))
                .andExpect(jsonPath("$.status").value("REALIZADO"))
                .andExpect(jsonPath("$.competencia").value(YearMonth.from(data).toString()))
                .andExpect(jsonPath("$.valor").value(245.9))
                .andExpect(jsonPath("$.categoriaNome").value("Alimentação"))
                .andExpect(jsonPath("$.editadoManualmente").value(false))
                .andExpect(jsonPath("$.recorrenciaId").isEmpty());
    }

    @Test
    void criarDespesaFuturaFicaPrevistaEReceitaHerdaTipoReceita() throws Exception {
        String token = novoUsuarioComToken();
        LocalDate futura = LocalDate.now().plusDays(40);

        JsonNode despesa = criarLancamento(token, corpo(categoriaId(token, "Energia"), "Luz", 100, futura));
        JsonNode receita = criarLancamento(token, corpo(categoriaId(token, "Salário"), "Salário", 6000, futura));

        assertThat(despesa.get("status").asText()).isEqualTo("PREVISTO");
        assertThat(despesa.get("natureza").asText()).isEqualTo("FIXA");
        assertThat(receita.get("tipo").asText()).isEqualTo("RECEITA");
        assertThat(receita.get("natureza").asText()).isEqualTo("FIXA");
    }

    @Test
    void naturezaEStatusInformadosPrevalecemETipoDoClienteEIgnorado() throws Exception {
        String token = novoUsuarioComToken();
        Map<String, Object> c = corpo(categoriaId(token, "Alimentação"), "Mercado", 50, LocalDate.now().minusDays(2));
        c.put("natureza", "FIXA");
        c.put("status", "PREVISTO");
        c.put("tipo", "RECEITA");
        c.put("observacao", "Bandeira amarela");

        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(c)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.natureza").value("FIXA"))
                .andExpect(jsonPath("$.status").value("PREVISTO"))
                .andExpect(jsonPath("$.tipo").value("DESPESA"))
                .andExpect(jsonPath("$.observacao").value("Bandeira amarela"));
    }

    @Test
    void criarValidaCamposObrigatoriosEFormatoDoValor() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Alimentação");
        LocalDate d = LocalDate.now();

        for (Object valorInvalido : new Object[]{0, -10, 10.123, "abc"}) {
            mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(corpo(cat, "X", valorInvalido, d))))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(4)));
        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(cat, "d".repeat(121), 10, d))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("descricao"));
        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"descricao\":\"x\",\"valor\":10,\"data\":\"31/12/2026\",\"categoriaId\":" + cat + "}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void criarEmCategoriaInativaRetorna422ECategoriaDeOutroUsuarioRetorna404() throws Exception {
        String token = novoUsuarioComToken();
        String outro = novoUsuarioComToken();
        long academia = categoriaId(token, "Academia");
        mockMvc.perform(patch("/api/v1/categorias/" + academia + "/desativar").header(AUTH, token))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(academia, "Mensalidade", 120, LocalDate.now()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_INATIVA"))
                .andExpect(jsonPath("$.detail").value(
                        "A categoria 'Academia' está inativa e não pode receber lançamentos."));

        long energiaDeOutro = categoriaId(outro, "Energia");
        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(energiaDeOutro, "Luz", 100, LocalDate.now()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void criarComStatusCanceladoRetorna422() throws Exception {
        String token = novoUsuarioComToken();
        Map<String, Object> c = corpo(categoriaId(token, "Lazer"), "Cinema", 40, LocalDate.now());
        c.put("status", "CANCELADO");
        mockMvc.perform(post("/api/v1/lancamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(c)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("STATUS_INVALIDO"));
    }

    // ---------- consulta, atualização, efetivar, cancelar, excluir ----------

    @Test
    void obterAtualizarERecalcularCompetencia() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Transporte");
        JsonNode criado = criarLancamento(token, corpo(cat, "Uber", 30, LocalDate.of(2025, 3, 10)));
        long id = criado.get("id").asLong();

        mockMvc.perform(get("/api/v1/lancamentos/" + id).header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.competencia").value("2025-03"));

        Map<String, Object> novo = corpo(categoriaId(token, "Salário"), "Bônus anual", 1500.5, LocalDate.of(2025, 4, 2));
        mockMvc.perform(put("/api/v1/lancamentos/" + id).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(novo)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.descricao").value("Bônus anual"))
                .andExpect(jsonPath("$.competencia").value("2025-04"))
                .andExpect(jsonPath("$.tipo").value("RECEITA"))
                .andExpect(jsonPath("$.natureza").value("VARIAVEL"))
                .andExpect(jsonPath("$.status").value("REALIZADO"))
                .andExpect(jsonPath("$.valor").value(1500.5));
    }

    @Test
    void efetivarPrevistoComAjustesERejeitarNovaEfetivacao() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Energia");
        long id = criarLancamento(token, corpo(cat, "Luz", 245.9, LocalDate.now().plusDays(60))).get("id").asLong();

        LocalDate efetiva = LocalDate.now().minusDays(1);
        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/efetivar").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("valor", 250.1, "data", efetiva.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REALIZADO"))
                .andExpect(jsonPath("$.valor").value(250.1))
                .andExpect(jsonPath("$.data").value(efetiva.toString()))
                .andExpect(jsonPath("$.competencia").value(YearMonth.from(efetiva).toString()));

        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/efetivar").header(AUTH, token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("STATUS_INVALIDO"));
    }

    @Test
    void efetivarSemCorpoMantemValorEData() throws Exception {
        String token = novoUsuarioComToken();
        LocalDate futura = LocalDate.now().plusDays(10);
        long id = criarLancamento(token, corpo(categoriaId(token, "Água"), "Água", 80, futura)).get("id").asLong();

        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/efetivar").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REALIZADO"))
                .andExpect(jsonPath("$.valor").value(80.0))
                .andExpect(jsonPath("$.data").value(futura.toString()));
    }

    @Test
    void efetivarValidaValorPositivo() throws Exception {
        String token = novoUsuarioComToken();
        long id = criarLancamento(token, corpo(categoriaId(token, "Água"), "Água", 80, LocalDate.now().plusDays(5)))
                .get("id").asLong();

        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/efetivar").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"valor\":-5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cancelarEIdempotenteEImpedeEdicao() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Lazer");
        long id = criarLancamento(token, corpo(cat, "Show", 300, LocalDate.now().plusDays(20))).get("id").asLong();

        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/cancelar").header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/cancelar").header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/lancamentos/" + id).header(AUTH, token))
                .andExpect(jsonPath("$.status").value("CANCELADO"));

        mockMvc.perform(put("/api/v1/lancamentos/" + id).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(cat, "Show", 310, LocalDate.now().plusDays(20)))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("LANCAMENTO_CANCELADO"));
        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/efetivar").header(AUTH, token))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void excluirLancamentoAvulso() throws Exception {
        String token = novoUsuarioComToken();
        long id = criarLancamento(token, corpo(categoriaId(token, "Compras"), "Camisa", 90, LocalDate.now()))
                .get("id").asLong();

        mockMvc.perform(delete("/api/v1/lancamentos/" + id).header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/lancamentos/" + id).header(AUTH, token))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/lancamentos/" + id).header(AUTH, token))
                .andExpect(status().isNotFound());
    }

    @Test
    void usuarioNaoAcessaLancamentoDeOutroUsuario() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        long cat = categoriaId(tokenA, "Alimentação");
        LocalDate data = LocalDate.now().plusDays(3);
        long id = criarLancamento(tokenA, corpo(cat, "Mercado", 100, data)).get("id").asLong();
        String url = "/api/v1/lancamentos/" + id;

        mockMvc.perform(get(url).header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(put(url).header(AUTH, tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(tokenB, "Alimentação"), "Roubado", 1, data))))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch(url + "/efetivar").header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(patch(url + "/cancelar").header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(delete(url).header(AUTH, tokenB)).andExpect(status().isNotFound());

        // intacto para o dono
        mockMvc.perform(get(url).header(AUTH, tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.descricao").value("Mercado"))
                .andExpect(jsonPath("$.status").value("PREVISTO"));
        // e a listagem de B não enxerga os dados de A
        mockMvc.perform(get("/api/v1/lancamentos").header(AUTH, tokenB))
                .andExpect(jsonPath("$.totalElementos").value(0));
    }

    // ---------- listagem ----------

    @Test
    void listaComFiltrosOrdenacaoPorDataDescEPaginacao() throws Exception {
        String token = novoUsuarioComToken();
        long alimentacao = categoriaId(token, "Alimentação");
        long salario = categoriaId(token, "Salário");
        long aluguel = categoriaId(token, "Aluguel");

        criarLancamento(token, corpo(alimentacao, "A", 10, LocalDate.of(2025, 3, 5)));
        criarLancamento(token, corpo(alimentacao, "B", 20, LocalDate.of(2025, 3, 20)));
        criarLancamento(token, corpo(salario, "C", 5000, LocalDate.of(2025, 3, 1)));
        criarLancamento(token, corpo(aluguel, "D", 1800, LocalDate.of(2025, 4, 10)));
        Map<String, Object> previsto = corpo(alimentacao, "E", 30, LocalDate.of(2025, 3, 25));
        previsto.put("status", "PREVISTO");
        previsto.put("natureza", "FIXA");
        criarLancamento(token, previsto);

        mockMvc.perform(get("/api/v1/lancamentos").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(5))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("D", "E", "B", "A", "C")));

        mockMvc.perform(get("/api/v1/lancamentos?competencia=2025-03").header(AUTH, token))
                .andExpect(jsonPath("$.totalElementos").value(4))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("E", "B", "A", "C")));
        mockMvc.perform(get("/api/v1/lancamentos?competencia=2025-03&tipo=RECEITA").header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("C")));
        mockMvc.perform(get("/api/v1/lancamentos?natureza=FIXA").header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("D", "E", "C")));
        mockMvc.perform(get("/api/v1/lancamentos?categoriaId=" + alimentacao).header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("E", "B", "A")));
        mockMvc.perform(get("/api/v1/lancamentos?status=PREVISTO").header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("E")));
        mockMvc.perform(get("/api/v1/lancamentos?competencia=2025-03&tipo=DESPESA&status=REALIZADO&categoriaId="
                        + alimentacao + "&natureza=VARIAVEL").header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("B", "A")));
        mockMvc.perform(get("/api/v1/lancamentos?competencia=2030-01").header(AUTH, token))
                .andExpect(jsonPath("$.totalElementos").value(0))
                .andExpect(jsonPath("$.conteudo", hasSize(0)));

        mockMvc.perform(get("/api/v1/lancamentos?size=2&page=1").header(AUTH, token))
                .andExpect(jsonPath("$.conteudo[*].descricao").value(contains("B", "A")))
                .andExpect(jsonPath("$.pagina").value(1))
                .andExpect(jsonPath("$.tamanho").value(2))
                .andExpect(jsonPath("$.totalElementos").value(5))
                .andExpect(jsonPath("$.totalPaginas").value(3));
    }

    @Test
    void listaCanceladosQuandoFiltradosPorStatus() throws Exception {
        String token = novoUsuarioComToken();
        long id = criarLancamento(token, corpo(categoriaId(token, "Lazer"), "Show", 100, LocalDate.of(2025, 6, 1)))
                .get("id").asLong();
        mockMvc.perform(patch("/api/v1/lancamentos/" + id + "/cancelar").header(AUTH, token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/lancamentos?status=CANCELADO").header(AUTH, token))
                .andExpect(jsonPath("$.totalElementos").value(1));
        mockMvc.perform(get("/api/v1/lancamentos?status=REALIZADO").header(AUTH, token))
                .andExpect(jsonPath("$.totalElementos").value(0));
        mockMvc.perform(get("/api/v1/lancamentos").header(AUTH, token))
                .andExpect(jsonPath("$.totalElementos").value(1));
    }

    @Test
    void listarValidaParametros() throws Exception {
        String token = novoUsuarioComToken();
        for (String query : new String[]{"competencia=2026-13", "competencia=abc", "tipo=X", "natureza=X",
                "status=X", "categoriaId=abc", "size=0", "size=101", "page=-1"}) {
            mockMvc.perform(get("/api/v1/lancamentos?" + query).header(AUTH, token))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/api/v1/lancamentos?size=100").header(AUTH, token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/lancamentos")).andExpect(status().isUnauthorized());
    }
}
