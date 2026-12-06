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
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class RecorrenciaIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;
    private final YearMonth atual = YearMonth.now();

    private Map<String, Object> corpo(long categoriaId, String descricao, Object valor, int dia, YearMonth inicio) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("descricao", descricao);
        m.put("categoriaId", categoriaId);
        m.put("valor", valor);
        m.put("diaVencimento", dia);
        m.put("competenciaInicio", inicio.toString());
        return m;
    }

    private JsonNode criarRecorrencia(String token, Map<String, Object> corpo) throws Exception {
        String resposta = mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta);
    }

    private JsonNode lancamentosDaCompetencia(String token, YearMonth competencia) throws Exception {
        return listarLancamentos(token, "competencia=" + competencia).get("conteudo");
    }

    private JsonNode unico(JsonNode conteudo) {
        assertThat(conteudo).hasSize(1);
        return conteudo.get(0);
    }

    private void atualizarRecorrencia(String token, long id, Map<String, Object> corpo) throws Exception {
        mockMvc.perform(put("/api/v1/recorrencias/" + id).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isOk());
    }

    // ---------- criação e materialização ----------

    @Test
    void criarGeraLancamentosPrevistosDoMesAtualEDoSeguinteApenas() throws Exception {
        String token = novoUsuarioComToken();
        long academia = categoriaId(token, "Academia");

        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(academia, "Academia", 120, 10, atual))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.natureza").value("FIXA"))
                .andExpect(jsonPath("$.ativa").value(true))
                .andExpect(jsonPath("$.categoriaNome").value("Academia"))
                .andExpect(jsonPath("$.competenciaInicio").value(atual.toString()))
                .andExpect(jsonPath("$.competenciaFim").isEmpty());

        for (YearMonth c : new YearMonth[]{atual, atual.plusMonths(1)}) {
            JsonNode l = unico(lancamentosDaCompetencia(token, c));
            assertThat(l.get("status").asText()).isEqualTo("PREVISTO");
            assertThat(l.get("descricao").asText()).isEqualTo("Academia");
            assertThat(l.get("data").asText()).isEqualTo(c.atDay(10).toString());
            assertThat(l.get("natureza").asText()).isEqualTo("FIXA");
            assertThat(l.get("tipo").asText()).isEqualTo("DESPESA");
            assertThat(l.get("recorrenciaId").isNull()).isFalse();
            assertThat(l.get("editadoManualmente").asBoolean()).isFalse();
        }
        // além do mês seguinte, nada é materializado
        assertThat(lancamentosDaCompetencia(token, atual.plusMonths(2))).isEmpty();
    }

    @Test
    void consultarVariasVezesNaoDuplicaLancamentos() throws Exception {
        String token = novoUsuarioComToken();
        criarRecorrencia(token, corpo(categoriaId(token, "Assinatura"), "Streaming", 30, 5, atual));

        for (int i = 0; i < 3; i++) {
            assertThat(lancamentosDaCompetencia(token, atual)).hasSize(1);
            assertThat(lancamentosDaCompetencia(token, atual.plusMonths(1))).hasSize(1);
            assertThat(listarLancamentos(token, "tipo=DESPESA").get("totalElementos").asInt()).isEqualTo(2);
        }
    }

    @Test
    void consultaDeCompetenciaPassadaMaterializaSobDemandaComDiaAjustado() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Aluguel");
        // dia 31 em fevereiro de 2025 (não bissexto) e de 2024 (bissexto)
        criarRecorrencia(token, corpo(cat, "Aluguel 2025", 1800, 31, YearMonth.of(2025, 1)));
        Map<String, Object> de2024 = corpo(cat, "Aluguel 2024", 1500, 31, YearMonth.of(2024, 1));
        de2024.put("competenciaFim", "2024-12");
        criarRecorrencia(token, de2024);

        JsonNode fev2025 = lancamentosDaCompetencia(token, YearMonth.of(2025, 2));
        assertThat(fev2025).hasSize(1);
        assertThat(fev2025.get(0).get("data").asText()).isEqualTo("2025-02-28");
        assertThat(fev2025.get(0).get("status").asText()).isEqualTo("PREVISTO");

        JsonNode fev2024 = lancamentosDaCompetencia(token, YearMonth.of(2024, 2));
        assertThat(fev2024).hasSize(1);
        assertThat(fev2024.get(0).get("data").asText()).isEqualTo("2024-02-29");

        assertThat(unico(lancamentosDaCompetencia(token, YearMonth.of(2025, 4))).get("data").asText())
                .isEqualTo("2025-04-30");
        assertThat(unico(lancamentosDaCompetencia(token, YearMonth.of(2025, 3))).get("data").asText())
                .isEqualTo("2025-03-31");
        // antes do início da regra não há nada
        assertThat(lancamentosDaCompetencia(token, YearMonth.of(2023, 12))).isEmpty();
        // e a repetição da consulta continua sem duplicar
        assertThat(lancamentosDaCompetencia(token, YearMonth.of(2025, 2))).hasSize(1);
    }

    @Test
    void periodoComFimNaoGeraLancamentosForaDoIntervalo() throws Exception {
        String token = novoUsuarioComToken();
        Map<String, Object> c = corpo(categoriaId(token, "Educação"), "Curso", 300, 15, atual);
        c.put("competenciaFim", atual.toString());
        criarRecorrencia(token, c);

        assertThat(lancamentosDaCompetencia(token, atual)).hasSize(1);
        assertThat(lancamentosDaCompetencia(token, atual.plusMonths(1))).isEmpty();
    }

    // ---------- alteração (RF21) ----------

    @Test
    void alterarAtualizaPrevistosFuturosMasNaoORealizado() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Academia");
        long id = criarRecorrencia(token, corpo(cat, "Academia", 120, 10, atual)).get("id").asLong();
        long lancamentoAtual = unico(lancamentosDaCompetencia(token, atual)).get("id").asLong();
        mockMvc.perform(patch("/api/v1/lancamentos/" + lancamentoAtual + "/efetivar").header(AUTH, token))
                .andExpect(status().isOk());

        atualizarRecorrencia(token, id, corpo(cat, "Academia Plus", 150, 20, atual));

        JsonNode realizado = unico(lancamentosDaCompetencia(token, atual));
        assertThat(realizado.get("status").asText()).isEqualTo("REALIZADO");
        assertThat(realizado.get("valor").decimalValue()).isEqualByComparingTo("120");
        assertThat(realizado.get("descricao").asText()).isEqualTo("Academia");

        JsonNode proximo = unico(lancamentosDaCompetencia(token, atual.plusMonths(1)));
        assertThat(proximo.get("status").asText()).isEqualTo("PREVISTO");
        assertThat(proximo.get("valor").decimalValue()).isEqualByComparingTo("150");
        assertThat(proximo.get("descricao").asText()).isEqualTo("Academia Plus");
        assertThat(proximo.get("data").asText()).isEqualTo(atual.plusMonths(1).atDay(20).toString());
        assertThat(proximo.get("editadoManualmente").asBoolean()).isFalse();
    }

    @Test
    void alterarNaoMudaLancamentoEditadoManualmente() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Energia");
        long id = criarRecorrencia(token, corpo(cat, "Energia", 200, 10, atual)).get("id").asLong();
        JsonNode doMesAtual = unico(lancamentosDaCompetencia(token, atual));

        // RF16: valor diferente neste mês, sem alterar a regra
        mockMvc.perform(put("/api/v1/lancamentos/" + doMesAtual.get("id").asLong()).header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("descricao", "Energia", "valor", 245.9,
                                "data", atual.atDay(10).toString(), "categoriaId", cat))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editadoManualmente").value(true))
                .andExpect(jsonPath("$.recorrenciaId").value(id));

        atualizarRecorrencia(token, id, corpo(cat, "Energia", 260, 12, atual));

        JsonNode editado = unico(lancamentosDaCompetencia(token, atual));
        assertThat(editado.get("valor").decimalValue()).isEqualByComparingTo("245.9");
        assertThat(editado.get("data").asText()).isEqualTo(atual.atDay(10).toString());
        JsonNode proximo = unico(lancamentosDaCompetencia(token, atual.plusMonths(1)));
        assertThat(proximo.get("valor").decimalValue()).isEqualByComparingTo("260");
    }

    @Test
    void alterarNaoAfetaLancamentosDeMesesPassados() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Assinatura");
        long id = criarRecorrencia(token, corpo(cat, "Streaming", 30, 5, atual.minusMonths(2))).get("id").asLong();
        JsonNode passado = unico(lancamentosDaCompetencia(token, atual.minusMonths(1)));
        assertThat(passado.get("status").asText()).isEqualTo("PREVISTO");

        atualizarRecorrencia(token, id, corpo(cat, "Streaming", 45, 5, atual.minusMonths(2)));

        JsonNode depois = unico(lancamentosDaCompetencia(token, atual.minusMonths(1)));
        assertThat(depois.get("valor").decimalValue()).isEqualByComparingTo("30");
        assertThat(unico(lancamentosDaCompetencia(token, atual)).get("valor").decimalValue())
                .isEqualByComparingTo("45");
    }

    @Test
    void definirFimCancelaPrevistosPosteriores() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Educação");
        long id = criarRecorrencia(token, corpo(cat, "Curso", 300, 15, atual)).get("id").asLong();

        Map<String, Object> comFim = corpo(cat, "Curso", 300, 15, atual);
        comFim.put("competenciaFim", atual.toString());
        atualizarRecorrencia(token, id, comFim);

        assertThat(unico(lancamentosDaCompetencia(token, atual)).get("status").asText()).isEqualTo("PREVISTO");
        assertThat(unico(lancamentosDaCompetencia(token, atual.plusMonths(1))).get("status").asText())
                .isEqualTo("CANCELADO");
    }

    // ---------- encerramento (RF22) ----------

    @Test
    void encerrarCancelaPrevistosFuturosMantemRealizadosENaoRematerializa() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Academia");
        long id = criarRecorrencia(token, corpo(cat, "Academia", 120, 10, atual)).get("id").asLong();
        long lancamentoAtual = unico(lancamentosDaCompetencia(token, atual)).get("id").asLong();
        mockMvc.perform(patch("/api/v1/lancamentos/" + lancamentoAtual + "/efetivar").header(AUTH, token))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/recorrencias/" + id).header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/recorrencias/" + id).header(AUTH, token)) // idempotente
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/recorrencias/" + id).header(AUTH, token))
                .andExpect(jsonPath("$.ativa").value(false));
        assertThat(unico(lancamentosDaCompetencia(token, atual)).get("status").asText()).isEqualTo("REALIZADO");
        assertThat(unico(lancamentosDaCompetencia(token, atual.plusMonths(1))).get("status").asText())
                .isEqualTo("CANCELADO");
        // consultas posteriores não recriam nada (e o cancelado segue único na competência)
        assertThat(lancamentosDaCompetencia(token, atual.plusMonths(1))).hasSize(1);
        mockMvc.perform(get("/api/v1/recorrencias?ativa=false").header(AUTH, token))
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/v1/recorrencias?ativa=true").header(AUTH, token))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void desativarEReativarViaPutCancelaERestauraOsPrevistos() throws Exception {
        String token = novoUsuarioComToken();
        long cat = categoriaId(token, "Assinatura");
        long id = criarRecorrencia(token, corpo(cat, "Streaming", 30, 5, atual)).get("id").asLong();

        Map<String, Object> inativa = corpo(cat, "Streaming", 30, 5, atual);
        inativa.put("ativa", false);
        atualizarRecorrencia(token, id, inativa);
        assertThat(unico(lancamentosDaCompetencia(token, atual)).get("status").asText()).isEqualTo("CANCELADO");

        Map<String, Object> ativa = corpo(cat, "Streaming", 30, 5, atual);
        ativa.put("ativa", true);
        atualizarRecorrencia(token, id, ativa);

        for (YearMonth c : new YearMonth[]{atual, atual.plusMonths(1)}) {
            assertThat(unico(lancamentosDaCompetencia(token, c)).get("status").asText()).isEqualTo("PREVISTO");
        }
    }

    // ---------- regras sobre lançamentos gerados ----------

    @Test
    void lancamentoGeradoNaoPodeSerExcluidoMasPodeSerCancelado() throws Exception {
        String token = novoUsuarioComToken();
        criarRecorrencia(token, corpo(categoriaId(token, "Academia"), "Academia", 120, 10, atual));
        long lancamento = unico(lancamentosDaCompetencia(token, atual)).get("id").asLong();

        mockMvc.perform(delete("/api/v1/lancamentos/" + lancamento).header(AUTH, token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("LANCAMENTO_GERADO"));
        mockMvc.perform(patch("/api/v1/lancamentos/" + lancamento + "/cancelar").header(AUTH, token))
                .andExpect(status().isNoContent());
    }

    // ---------- validação e isolamento ----------

    @Test
    void criarValidaCamposPeriodoECategoria() throws Exception {
        String token = novoUsuarioComToken();
        String outro = novoUsuarioComToken();
        long academia = categoriaId(token, "Academia");

        for (int diaInvalido : new int[]{0, 32, -1}) {
            mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(corpo(academia, "A", 10, diaInvalido, atual))))
                    .andExpect(status().isBadRequest());
        }
        for (Object valorInvalido : new Object[]{0, -5, 10.123}) {
            mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(corpo(academia, "A", valorInvalido, 10, atual))))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(5)));

        Map<String, Object> periodoInvalido = corpo(academia, "A", 10, 10, atual);
        periodoInvalido.put("competenciaFim", atual.minusMonths(1).toString());
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(periodoInvalido)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("PERIODO_INVALIDO"));

        mockMvc.perform(patch("/api/v1/categorias/" + academia + "/desativar").header(AUTH, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(academia, "A", 10, 10, atual))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CATEGORIA_INATIVA"));

        long energiaDeOutro = categoriaId(outro, "Energia");
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(energiaDeOutro, "A", 10, 10, atual))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/recorrencias")).andExpect(status().isUnauthorized());
    }

    @Test
    void receitaRecorrenteGeraReceitaPrevista() throws Exception {
        String token = novoUsuarioComToken();
        criarRecorrencia(token, corpo(categoriaId(token, "Salário"), "Salário", 6000, 5, atual));

        JsonNode l = unico(lancamentosDaCompetencia(token, atual));
        assertThat(l.get("tipo").asText()).isEqualTo("RECEITA");
        assertThat(l.get("natureza").asText()).isEqualTo("FIXA");
        assertThat(l.get("valor").decimalValue()).isEqualByComparingTo("6000");
    }

    @Test
    void usuarioNaoAcessaRecorrenciaDeOutroUsuario() throws Exception {
        String tokenA = novoUsuarioComToken();
        String tokenB = novoUsuarioComToken();
        long catA = categoriaId(tokenA, "Academia");
        long id = criarRecorrencia(tokenA, corpo(catA, "Academia", 120, 10, atual)).get("id").asLong();
        String url = "/api/v1/recorrencias/" + id;

        mockMvc.perform(get(url).header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(put(url).header(AUTH, tokenB).contentType(MediaType.APPLICATION_JSON)
                        .content(json(corpo(categoriaId(tokenB, "Academia"), "Roubada", 1, 1, atual))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(url).header(AUTH, tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/recorrencias").header(AUTH, tokenB))
                .andExpect(jsonPath("$", hasSize(0)));

        // a regra e os lançamentos de A seguem intactos, e B não os enxerga
        mockMvc.perform(get(url).header(AUTH, tokenA)).andExpect(jsonPath("$.ativa").value(true));
        assertThat(lancamentosDaCompetencia(tokenA, atual)).hasSize(1);
        assertThat(lancamentosDaCompetencia(tokenB, atual)).isEmpty();
    }

    @Test
    void valoresDeLancamentoGeradoUsamEscala2() throws Exception {
        String token = novoUsuarioComToken();
        criarRecorrencia(token, corpo(categoriaId(token, "Internet/Telefone"), "Internet", 99.9, 1, atual));

        JsonNode l = unico(lancamentosDaCompetencia(token, atual));
        assertThat(l.get("valor").decimalValue()).isEqualByComparingTo("99.90");
        assertThat(LocalDate.parse(l.get("data").asText()).getDayOfMonth()).isEqualTo(1);
    }
}
