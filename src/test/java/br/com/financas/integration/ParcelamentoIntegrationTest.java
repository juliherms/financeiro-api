package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class ParcelamentoIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;
    private static final LocalDate PRIMEIRA = LocalDate.of(2030, 1, 15);

    private Map<String, Object> corpo(long categoriaId, String descricao, Object valorParcela, int total,
                                      Integer inicial, LocalDate primeira) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("descricao", descricao);
        m.put("categoriaId", categoriaId);
        m.put("valorParcela", valorParcela);
        m.put("totalParcelas", total);
        if (inicial != null) {
            m.put("parcelaInicial", inicial);
        }
        m.put("dataPrimeiraParcela", primeira.toString());
        return m;
    }

    private JsonNode criar(String token, Map<String, Object> corpo) throws Exception {
        String resposta = mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    private JsonNode detalhe(String token, long id) throws Exception {
        String resposta = mockMvc.perform(get("/api/v1/parcelamentos/" + id).header(AUTH, token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    private JsonNode criarFinanciamento30De48(String token) throws Exception {
        Map<String, Object> c = corpo(categoriaId(token, "Financiamento"), "Financiamento do carro", 900, 48, 30, PRIMEIRA);
        c.put("valorContratado", 38000);
        return criar(token, c);
    }

    // ---------- criação (RF23/RF24/RF26) ----------

    @Test
    void parcelamentoComecandoNa30De48Gera19ParcelasPrevistasFixas() throws Exception {
        String token = novoUsuarioComToken();

        JsonNode d = criarFinanciamento30De48(token);

        assertThat(d.at("/parcelamento/id").isNumber()).isTrue();
        assertThat(d.at("/parcelamento/status").asText()).isEqualTo("ATIVO");
        assertThat(d.at("/parcelamento/parcelaInicial").asInt()).isEqualTo(30);
        assertThat(d.at("/parcelamento/totalParcelas").asInt()).isEqualTo(48);
        assertThat(d.at("/parcelamento/valorContratado").decimalValue()).isEqualByComparingTo("38000");
        assertThat(d.at("/parcelamento/categoriaNome").asText()).isEqualTo("Financiamento");
        assertThat(d.get("parcelasPagas").asInt()).isZero();
        assertThat(d.get("parcelasRestantes").asInt()).isEqualTo(19);
        assertThat(d.get("valorPago").decimalValue()).isEqualByComparingTo("0");
        assertThat(d.get("saldoDevedorEstimado").decimalValue()).isEqualByComparingTo("17100.00");
        assertThat(d.get("dataUltimaParcela").asText()).isEqualTo(PRIMEIRA.plusMonths(18).toString());
        assertThat(d.get("lancamentoQuitacao").isNull()).isTrue();

        JsonNode parcelas = d.get("parcelas");
        assertThat(parcelas).hasSize(19);
        assertThat(parcelas.get(0).get("descricao").asText()).isEqualTo("Financiamento do carro (30/48)");
        assertThat(parcelas.get(0).get("numeroParcela").asInt()).isEqualTo(30);
        assertThat(parcelas.get(0).get("data").asText()).isEqualTo("2030-01-15");
        assertThat(parcelas.get(18).get("descricao").asText()).isEqualTo("Financiamento do carro (48/48)");
        assertThat(parcelas.get(18).get("data").asText()).isEqualTo("2031-07-15");
        for (JsonNode p : parcelas) {
            assertThat(p.get("status").asText()).isEqualTo("PREVISTO");
            assertThat(p.get("natureza").asText()).isEqualTo("FIXA");
            assertThat(p.get("tipo").asText()).isEqualTo("DESPESA");
            assertThat(p.get("valor").decimalValue()).isEqualByComparingTo("900");
            assertThat(p.get("parcelamentoId").asLong()).isEqualTo(d.at("/parcelamento/id").asLong());
        }
    }

    @Test
    void parcelasGeradasAparecemNaListagemDeLancamentosNosMesesFuturos() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Empréstimo");
        criar(token, corpo(cat, "Empréstimo pessoal", 400, 6, null, PRIMEIRA));

        JsonNode lista = listarLancamentos(token, "categoriaId=" + cat + "&status=PREVISTO");
        assertThat(lista.get("totalElementos").asInt()).isEqualTo(6);
        JsonNode mes = listarLancamentos(token, "competencia=2030-03").get("conteudo");
        assertThat(mes).hasSize(1);
        assertThat(mes.get(0).get("descricao").asText()).isEqualTo("Empréstimo pessoal (3/6)");
    }

    @Test
    void parcelaInicialOmitidaGeraTodasAsParcelasEDiaFimDeMesNaoDeriva() throws Exception {
        String token = novoUsuarioComToken();

        JsonNode d = criar(token, corpo(categoriaId(token, "Compras"), "Notebook", 500, 4, null,
                LocalDate.of(2030, 1, 31)));

        JsonNode parcelas = d.get("parcelas");
        assertThat(parcelas).hasSize(4);
        assertThat(parcelas.get(0).get("descricao").asText()).isEqualTo("Notebook (1/4)");
        assertThat(parcelas.get(0).get("data").asText()).isEqualTo("2030-01-31");
        assertThat(parcelas.get(1).get("data").asText()).isEqualTo("2030-02-28");
        assertThat(parcelas.get(2).get("data").asText()).isEqualTo("2030-03-31");
        assertThat(parcelas.get(3).get("data").asText()).isEqualTo("2030-04-30");
        assertThat(d.at("/parcelamento/parcelaInicial").asInt()).isEqualTo(1);
    }

    @Test
    void listaEConsultaParcelamentosDoUsuario() throws Exception {
        String token = novoUsuarioComToken();
        long id1 = criarFinanciamento30De48(token).at("/parcelamento/id").asLong();
        long id2 = criar(token, corpo(categoriaId(token, "Empréstimo"), "Empréstimo", 300, 12, null, PRIMEIRA))
                .at("/parcelamento/id").asLong();

        mockMvc.perform(get("/api/v1/parcelamentos").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(id2))
                .andExpect(jsonPath("$[1].id").value(id1))
                .andExpect(jsonPath("$[0].parcelas").doesNotExist());
        mockMvc.perform(get("/api/v1/parcelamentos/" + id1).header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcelasRestantes").value(19));
    }

    // ---------- acompanhamento das parcelas ----------

    @Test
    void efetivarParcelaAtualizaPagasRestantesValorPagoESaldoDevedor() throws Exception {
        String token = novoUsuarioComToken();
        JsonNode criado = criarFinanciamento30De48(token);
        long id = criado.at("/parcelamento/id").asLong();
        long primeiraParcela = criado.get("parcelas").get(0).get("id").asLong();

        mockMvc.perform(patch("/api/v1/lancamentos/" + primeiraParcela + "/efetivar").header(AUTH, token))
                .andExpect(status().isOk());

        JsonNode d = detalhe(token, id);
        assertThat(d.get("parcelasPagas").asInt()).isEqualTo(1);
        assertThat(d.get("parcelasRestantes").asInt()).isEqualTo(18);
        assertThat(d.get("valorPago").decimalValue()).isEqualByComparingTo("900");
        assertThat(d.get("saldoDevedorEstimado").decimalValue()).isEqualByComparingTo("16200");
    }

    @Test
    void cancelarParcelaReduzOSaldoDevedor() throws Exception {
        String token = novoUsuarioComToken();
        JsonNode criado = criarFinanciamento30De48(token);
        long id = criado.at("/parcelamento/id").asLong();
        long parcela = criado.get("parcelas").get(5).get("id").asLong();

        mockMvc.perform(patch("/api/v1/lancamentos/" + parcela + "/cancelar").header(AUTH, token))
                .andExpect(status().isNoContent());

        JsonNode d = detalhe(token, id);
        assertThat(d.get("parcelasRestantes").asInt()).isEqualTo(18);
        assertThat(d.get("saldoDevedorEstimado").decimalValue()).isEqualByComparingTo("16200");
    }

    @Test
    void parcelaGeradaNaoPodeSerExcluidaMasPodeSerEditadaIndividualmente() throws Exception {
        String token = novoUsuarioComToken();
        JsonNode criado = criarFinanciamento30De48(token);
        long cat = categoriaId(token, "Financiamento");
        long parcela = criado.get("parcelas").get(2).get("id").asLong();

        mockMvc.perform(delete("/api/v1/lancamentos/" + parcela).header(AUTH, token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("LANCAMENTO_GERADO"));

        mockMvc.perform(put("/api/v1/lancamentos/" + parcela).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("descricao", "Financiamento do carro (32/48)", "valor", 950,
                                "data", "2030-03-20", "categoriaId", cat))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editadoManualmente").value(true))
                .andExpect(jsonPath("$.parcelamentoId").value(criado.at("/parcelamento/id").asLong()))
                .andExpect(jsonPath("$.numeroParcela").value(32));
    }

    // ---------- quitação (RF25) ----------

    @Test
    void quitarCancelaPrevistasPreservaPagasECriaLancamentoDeQuitacao() throws Exception {
        String token = novoUsuarioComToken();
        JsonNode criado = criarFinanciamento30De48(token);
        long id = criado.at("/parcelamento/id").asLong();
        long cat = categoriaId(token, "Financiamento");
        long primeiraParcela = criado.get("parcelas").get(0).get("id").asLong();
        mockMvc.perform(patch("/api/v1/lancamentos/" + primeiraParcela + "/efetivar").header(AUTH, token))
                .andExpect(status().isOk());

        LocalDate data = LocalDate.now().minusDays(1);
        String resposta = mockMvc.perform(post("/api/v1/parcelamentos/" + id + "/quitar").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("valorQuitacao", 5000, "data", data.toString()))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode d = objectMapper.readTree(resposta);

        assertThat(d.at("/parcelamento/status").asText()).isEqualTo("QUITADO");
        assertThat(d.get("parcelasPagas").asInt()).isEqualTo(1);
        assertThat(d.get("parcelasRestantes").asInt()).isZero();
        assertThat(d.get("saldoDevedorEstimado").decimalValue()).isEqualByComparingTo("0");
        assertThat(d.get("valorPago").decimalValue()).isEqualByComparingTo("5900");
        JsonNode quitacao = d.get("lancamentoQuitacao");
        assertThat(quitacao.get("descricao").asText()).isEqualTo("Financiamento do carro (quitação)");
        assertThat(quitacao.get("status").asText()).isEqualTo("REALIZADO");
        assertThat(quitacao.get("valor").decimalValue()).isEqualByComparingTo("5000");
        assertThat(quitacao.get("data").asText()).isEqualTo(data.toString());
        assertThat(quitacao.get("natureza").asText()).isEqualTo("FIXA");
        assertThat(quitacao.get("numeroParcela").isNull()).isTrue();

        assertThat(listarLancamentos(token, "categoriaId=" + cat + "&status=PREVISTO").get("totalElementos").asInt())
                .isZero();
        assertThat(listarLancamentos(token, "categoriaId=" + cat + "&status=CANCELADO").get("totalElementos").asInt())
                .isEqualTo(18);
        assertThat(listarLancamentos(token, "categoriaId=" + cat + "&status=REALIZADO").get("totalElementos").asInt())
                .isEqualTo(2);
    }

    @Test
    void quitarSemValorApenasCancelaAsParcelasPrevistas() throws Exception {
        String token = novoUsuarioComToken();
        long id = criarFinanciamento30De48(token).at("/parcelamento/id").asLong();

        mockMvc.perform(post("/api/v1/parcelamentos/" + id + "/quitar").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("data", LocalDate.now().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcelamento.status").value("QUITADO"))
                .andExpect(jsonPath("$.parcelasRestantes").value(0))
                .andExpect(jsonPath("$.lancamentoQuitacao").isEmpty());
    }

    @Test
    void quitarDeNovoOuComCorpoInvalidoFalha() throws Exception {
        String token = novoUsuarioComToken();
        long id = criarFinanciamento30De48(token).at("/parcelamento/id").asLong();
        String url = "/api/v1/parcelamentos/" + id + "/quitar";

        mockMvc.perform(post(url).header(AUTH, token).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(url).header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("valorQuitacao", 0, "data", LocalDate.now().toString()))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post(url).header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("data", LocalDate.now().toString()))))
                .andExpect(status().isOk());
        mockMvc.perform(post(url).header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("data", LocalDate.now().toString()))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("PARCELAMENTO_NAO_ATIVO"));
    }

    // ---------- validação e isolamento ----------

    @Test
    void criarValidaCamposECategoria() throws Exception {
        String token = novoUsuarioComToken();
        String outro = novoUsuarioComToken();
        long financiamento = categoriaId(token, "Financiamento");

        for (int totalInvalido : new int[]{0, 601}) {
            mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(corpo(financiamento, "X", 100, totalInvalido, null, PRIMEIRA))))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(financiamento, "X", 0, 10, null, PRIMEIRA))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(financiamento, "X", 100, 10, 0, PRIMEIRA))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(financiamento, "d".repeat(101), 100, 10, null, PRIMEIRA))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("descricao"));
        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(5)));

        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(financiamento, "X", 100, 10, 11, PRIMEIRA))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("PARCELA_INICIAL_INVALIDA"));

        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(token, "Salário"), "X", 100, 10, null, PRIMEIRA))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("TIPO_INCOMPATIVEL"));

        mockMvc.perform(patch("/api/v1/categorias/" + financiamento + "/desativar").header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(financiamento, "X", 100, 10, null, PRIMEIRA))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_INATIVA"));

        mockMvc.perform(post("/api/v1/parcelamentos").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(outro, "Financiamento"), "X", 100, 10, null, PRIMEIRA))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/parcelamentos")).andExpect(status().isUnauthorized());

        // nada foi criado pelas tentativas inválidas
        mockMvc.perform(get("/api/v1/parcelamentos").header(AUTH, token)).andExpect(jsonPath("$", hasSize(0)));
        assertThat(listarLancamentos(token, "tipo=DESPESA").get("totalElementos").asInt()).isZero();
    }

    @Test
    void usuarioNaoAcessaParcelamentoDeOutroUsuario() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        long id = criarFinanciamento30De48(tokenA).at("/parcelamento/id").asLong();

        mockMvc.perform(get("/api/v1/parcelamentos/" + id).header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/parcelamentos/" + id + "/quitar").header(AUTH, tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("data", LocalDate.now().toString()))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/parcelamentos").header(AUTH, tokenB)).andExpect(jsonPath("$", hasSize(0)));

        // intacto para o dono
        JsonNode d = detalhe(tokenA, id);
        assertThat(d.at("/parcelamento/status").asText()).isEqualTo("ATIVO");
        assertThat(d.get("parcelasRestantes").asInt()).isEqualTo(19);
        assertThat(listarLancamentos(tokenB, "tipo=DESPESA").get("totalElementos").asInt()).isZero();
    }
}
