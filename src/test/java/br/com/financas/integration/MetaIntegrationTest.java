package br.com.financas.integration;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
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

/** Datas relativas ao mês corrente, para o teste não depender do dia em que roda. */
class MetaIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private Map<String, Object> taxa(String nome, Object percentual) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", nome);
        m.put("tipo", "TAXA_POUPANCA");
        m.put("percentualAlvo", percentual);
        return m;
    }

    private Map<String, Object> valor(String nome, Object valorAlvo, String dataAlvo) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", nome);
        m.put("tipo", "VALOR_ACUMULADO");
        m.put("valorAlvo", valorAlvo);
        if (dataAlvo != null) {
            m.put("dataAlvo", dataAlvo);
        }
        return m;
    }

    private long criar(String token, Map<String, Object> corpo) throws Exception {
        String resposta = mockMvc.perform(post("/api/v1/metas").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resposta).get("id").asLong();
    }

    /** Salário de 5.000 recorrente desde o mês corrente: acumulado 5.000, 10.000, 15.000… (saldo inicial 0). */
    private String usuarioComSalario() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        definirSaldoInicial(token, 0, atual.minusMonths(1));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("descricao", "Salário");
        r.put("categoriaId", categoriaId(token, "Salário"));
        r.put("valor", 5000);
        r.put("diaVencimento", 5);
        r.put("competenciaInicio", atual.toString());
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(r)))
                .andExpect(status().isCreated());
        return token;
    }

    // ---------- CRUD ----------

    @Test
    void criaListaAtualizaERemoveMeta() throws Exception {
        String token = novoUsuarioComToken();
        long id = criar(token, taxa("Poupar 20%", 20));

        mockMvc.perform(get("/api/v1/metas").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nome").value("Poupar 20%"))
                .andExpect(jsonPath("$[0].tipo").value("TAXA_POUPANCA"))
                .andExpect(jsonPath("$[0].percentualAlvo").value(20.0))
                .andExpect(jsonPath("$[0].ativa").value(true));

        mockMvc.perform(put("/api/v1/metas/" + id).header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(valor("Reserva", 10000, "2030-12-31"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("VALOR_ACUMULADO"))
                .andExpect(jsonPath("$.valorAlvo").value(10000.0))
                .andExpect(jsonPath("$.percentualAlvo").value(nullValue()))
                .andExpect(jsonPath("$.dataAlvo").value("2030-12-31"));

        mockMvc.perform(delete("/api/v1/metas/" + id).header(AUTH, token)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/metas").header(AUTH, token)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void validacaoRetorna400E422() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(taxa("A", 0)))).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(taxa("A", 101)))).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(valor("A", -5, null)))).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "", "tipo", "OUTRO")))).andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Sem alvo", "tipo", "TAXA_POUPANCA"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("PERCENTUAL_ALVO_OBRIGATORIO"));
        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nome", "Sem valor", "tipo", "VALOR_ACUMULADO"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("VALOR_ALVO_OBRIGATORIO"));
    }

    @Test
    void recursoDeOutroUsuarioRetorna404EListaFicaIsolada() throws Exception {
        String dono = novoUsuarioComToken();
        String outro = novoUsuarioComToken();
        long id = criar(dono, taxa("Minha", 15));

        mockMvc.perform(put("/api/v1/metas/" + id).header(AUTH, outro).contentType(MediaType.APPLICATION_JSON)
                        .content(json(taxa("Roubada", 10)))).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/metas/" + id).header(AUTH, outro)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/metas").header(AUTH, outro)).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/v1/metas").header(AUTH, dono)).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mockMvc.perform(get("/api/v1/metas")).andExpect(status().isUnauthorized());
    }

    // ---------- progresso ----------

    @Test
    void metaDeTaxaUsaATaxaRealDoMesCorrente() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        Map<String, Object> salario = new LinkedHashMap<>();
        salario.put("descricao", "Salário");
        salario.put("valor", 5000);
        salario.put("data", atual.atDay(1).toString());
        salario.put("categoriaId", categoriaId(token, "Salário"));
        criarLancamento(token, salario);
        Map<String, Object> aluguel = new LinkedHashMap<>(salario);
        aluguel.put("descricao", "Aluguel");
        aluguel.put("valor", 4000);
        aluguel.put("categoriaId", categoriaId(token, "Aluguel"));
        criarLancamento(token, aluguel);
        criar(token, taxa("Meta 20%", 20));
        criar(token, taxa("Meta 40%", 40));

        mockMvc.perform(get("/api/v1/metas").header(AUTH, token))
                .andExpect(jsonPath("$[0].nome").value("Meta 20%"))
                .andExpect(jsonPath("$[0].progresso.competencia").value(atual.toString()))
                .andExpect(jsonPath("$[0].progresso.taxaAtual").value(20.0))
                .andExpect(jsonPath("$[0].progresso.atingida").value(true))
                .andExpect(jsonPath("$[1].progresso.percentualAtingido").value(50.0))
                .andExpect(jsonPath("$[1].progresso.atingida").value(false));
    }

    @Test
    void metaDeTaxaSemReceitaNoMesFicaSemTaxa() throws Exception {
        String token = novoUsuarioComToken();
        criar(token, taxa("Meta", 20));

        mockMvc.perform(get("/api/v1/metas").header(AUTH, token))
                .andExpect(jsonPath("$[0].progresso.taxaAtual").value(nullValue()))
                .andExpect(jsonPath("$[0].progresso.atingida").value(false));
    }

    @Test
    void metaDeValorTemDataPrevistaESituacaoAPartirDoCenarioBase() throws Exception {
        String token = usuarioComSalario();
        YearMonth atual = YearMonth.now();
        criar(token, valor("A tempo", 12000, atual.plusMonths(10).atDay(1).toString()));
        criar(token, valor("Atrasada", 12000, atual.atDay(1).toString()));
        criar(token, valor("Impossivel", 99999999, null));
        criar(token, valor("Ja atingida", 4000, null));

        mockMvc.perform(get("/api/v1/metas").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[?(@.nome=='A tempo')].progresso.competenciaPrevista")
                        .value(atual.plusMonths(2).toString()))
                .andExpect(jsonPath("$[?(@.nome=='A tempo')].progresso.situacao").value("NO_PRAZO"))
                .andExpect(jsonPath("$[?(@.nome=='A tempo')].progresso.saldoAtual").value(5000.0))
                .andExpect(jsonPath("$[?(@.nome=='A tempo')].progresso.percentualAtingido").value(41.67))
                .andExpect(jsonPath("$[?(@.nome=='Atrasada')].progresso.situacao").value("ATRASADA"))
                .andExpect(jsonPath("$[?(@.nome=='Impossivel')].progresso.competenciaPrevista")
                        .value(org.hamcrest.Matchers.contains(nullValue())))
                .andExpect(jsonPath("$[?(@.nome=='Impossivel')].progresso.situacao").value("INATINGIVEL_NO_HORIZONTE"))
                .andExpect(jsonPath("$[?(@.nome=='Ja atingida')].progresso.atingida").value(true))
                .andExpect(jsonPath("$[?(@.nome=='Ja atingida')].progresso.competenciaPrevista").value(atual.toString()))
                .andExpect(jsonPath("$[?(@.nome=='Ja atingida')].progresso.situacao").value("NO_PRAZO"));
    }

    @Test
    void metaInativaNaoTemProgresso() throws Exception {
        String token = novoUsuarioComToken();
        Map<String, Object> m = taxa("Pausada", 20);
        m.put("ativa", false);
        criar(token, m);

        mockMvc.perform(get("/api/v1/metas").header(AUTH, token))
                .andExpect(jsonPath("$[0].ativa").value(false))
                .andExpect(jsonPath("$[0].progresso").value(nullValue()));
    }

    @Test
    void respostaDeCriacaoJaTrazOProgresso() throws Exception {
        String token = usuarioComSalario();

        mockMvc.perform(post("/api/v1/metas").header(AUTH, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(valor("Reserva", 12000, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.progresso.situacao").value("NO_PRAZO"))
                .andExpect(jsonPath("$.progresso.competenciaPrevista").value(YearMonth.now().plusMonths(2).toString()));
    }
}
