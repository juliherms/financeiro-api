package br.com.financas.integration;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Datas relativas ao mês corrente, para o teste não depender do dia em que roda. */
class AlertaSaudeIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private JsonNode lancamento(String token, String categoria, String descricao, int valor, String data,
                                String natureza, String status) throws Exception {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("descricao", descricao);
        l.put("valor", valor);
        l.put("data", data);
        l.put("categoriaId", categoriaId(token, categoria));
        if (natureza != null) {
            l.put("natureza", natureza);
        }
        if (status != null) {
            l.put("status", status);
        }
        return criarLancamento(token, l);
    }

    private void postJson(String url, String token, Map<String, Object> corpo) throws Exception {
        mockMvc.perform(post(url).header(AUTH, token).contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().isCreated());
    }

    // ---------- alertas ----------

    @Test
    void usuarioSemProblemasNaoTemAlertas() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/alertas").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void geraAlertasDeSaldoOrcamentoVencidoEMetaOrdenadosPorSeveridade() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        definirSaldoInicial(token, 0, atual);

        // Despesa recorrente sem receita: saldo mensal e acumulado negativos em todo o horizonte.
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("descricao", "Aluguel");
        rec.put("categoriaId", categoriaId(token, "Aluguel"));
        rec.put("valor", 300);
        rec.put("diaVencimento", 5);
        rec.put("competenciaInicio", atual.toString());
        postJson("/api/v1/recorrencias", token, rec);

        // Orçamento estourado no mês corrente (gasto realizado no dia 1º).
        Map<String, Object> orc = new LinkedHashMap<>();
        orc.put("categoriaId", categoriaId(token, "Alimentação"));
        orc.put("valorLimite", 100);
        orc.put("competenciaInicio", atual.toString());
        postJson("/api/v1/orcamentos", token, orc);
        lancamento(token, "Alimentação", "Mercado", 150, atual.atDay(1).toString(), "VARIAVEL", "REALIZADO");

        // Despesa prevista de um mês passado: vencida.
        long vencido = lancamento(token, "Energia", "Luz atrasada", 120,
                atual.minusMonths(1).atEndOfMonth().toString(), null, "PREVISTO").get("id").asLong();

        // Meta de valor com data alvo já passada e saldo negativo: inatingível (não gera alerta de atraso).
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("nome", "Reserva");
        meta.put("tipo", "VALOR_ACUMULADO");
        meta.put("valorAlvo", 1000);
        meta.put("dataAlvo", atual.atDay(1).toString());
        postJson("/api/v1/metas", token, meta);

        mockMvc.perform(get("/api/v1/alertas").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo").value("SALDO_ACUMULADO_NEGATIVO_PROJETADO"))
                .andExpect(jsonPath("$[0].severidade").value("CRITICA"))
                .andExpect(jsonPath("$[0].competencia").value(atual.toString()))
                .andExpect(jsonPath("$[?(@.codigo=='SALDO_MENSAL_NEGATIVO_PROJETADO')].severidade").value(
                        hasItem("ALTA")))
                .andExpect(jsonPath("$[?(@.codigo=='ORCAMENTO_ESTOURADO')]", hasSize(1)))
                .andExpect(jsonPath("$[?(@.codigo=='ORCAMENTO_ESTOURADO')].referenciaTipo").value(hasItem("CATEGORIA")))
                .andExpect(jsonPath("$[?(@.codigo=='ORCAMENTO_ESTOURADO')].mensagem").value(
                        hasItem(org.hamcrest.Matchers.containsString("Alimentação"))))
                .andExpect(jsonPath("$[?(@.codigo=='LANCAMENTO_VENCIDO')].referenciaId").value(hasItem((int) vencido)))
                .andExpect(jsonPath("$[?(@.codigo=='LANCAMENTO_VENCIDO')].competencia").value(
                        hasItem(atual.minusMonths(1).toString())))
                .andExpect(jsonPath("$[?(@.codigo=='META_ATRASADA')]", hasSize(0)))
                .andExpect(jsonPath("$[?(@.codigo=='ORCAMENTO_ATENCAO')]", hasSize(0)));
    }

    @Test
    void endividamentoAcimaDe30PorCentoDaReceitaGeraAlerta() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        definirSaldoInicial(token, 100000, atual);
        lancamento(token, "Salário", "Salário", 5000, atual.atDay(1).toString(), null, null);
        lancamento(token, "Financiamento", "Parcela", 1600, atual.atDay(1).toString(), null, null);

        mockMvc.perform(get("/api/v1/alertas").header(AUTH, token))
                .andExpect(jsonPath("$[?(@.codigo=='ENDIVIDAMENTO_ELEVADO')]", hasSize(1)))
                .andExpect(jsonPath("$[?(@.codigo=='ENDIVIDAMENTO_ELEVADO')].severidade").value(hasItem("ALTA")))
                .andExpect(jsonPath("$[?(@.codigo=='ENDIVIDAMENTO_ELEVADO')].mensagem").value(
                        hasItem(org.hamcrest.Matchers.containsString("32"))));
    }

    @Test
    void metaAtrasadaGeraAlertaComReferenciaDaMeta() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        definirSaldoInicial(token, 0, atual.minusMonths(1));
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("descricao", "Salário");
        rec.put("categoriaId", categoriaId(token, "Salário"));
        rec.put("valor", 5000);
        rec.put("diaVencimento", 5);
        rec.put("competenciaInicio", atual.toString());
        postJson("/api/v1/recorrencias", token, rec);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("nome", "Entrada do carro");
        meta.put("tipo", "VALOR_ACUMULADO");
        meta.put("valorAlvo", 12000);
        meta.put("dataAlvo", atual.atDay(1).toString());
        postJson("/api/v1/metas", token, meta);

        mockMvc.perform(get("/api/v1/alertas").header(AUTH, token))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].codigo").value("META_ATRASADA"))
                .andExpect(jsonPath("$[0].severidade").value("MEDIA"))
                .andExpect(jsonPath("$[0].referenciaTipo").value("META"))
                .andExpect(jsonPath("$[0].mensagem").value(org.hamcrest.Matchers.containsString("Entrada do carro")));
    }

    @Test
    void alertasNaoVazamEntreUsuariosENecessitamToken() throws Exception {
        String comProblema = novoUsuarioComToken();
        lancamento(comProblema, "Energia", "Luz atrasada", 120,
                YearMonth.now().minusMonths(1).atEndOfMonth().toString(), null, "PREVISTO");
        String outro = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/alertas").header(AUTH, comProblema)).andExpect(jsonPath("$[?(@.codigo=='LANCAMENTO_VENCIDO')]", hasSize(1)));
        mockMvc.perform(get("/api/v1/alertas").header(AUTH, outro)).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get("/api/v1/alertas")).andExpect(status().isUnauthorized());
    }

    // ---------- saúde financeira ----------

    /** Mês fechado: receita 5.000; fixas 2.500 (1.000 de dívida); variável 500 → poupança 40%, fixos 50%, dívidas 20%. */
    private String usuarioComMesFechado() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth fechado = YearMonth.now().minusMonths(1);
        definirSaldoInicial(token, 0, fechado);
        String dia = fechado.atDay(5).toString();
        lancamento(token, "Salário", "Salário", 5000, dia, null, null);
        lancamento(token, "Aluguel", "Aluguel", 1500, dia, null, null);
        lancamento(token, "Financiamento", "Parcela", 1000, dia, null, null);
        lancamento(token, "Alimentação", "Mercado", 500, dia, null, null);
        return token;
    }

    @Test
    void saudePadraoEOUltimoMesFechadoComIndicadoresEScore() throws Exception {
        String token = usuarioComMesFechado();

        mockMvc.perform(get("/api/v1/saude-financeira").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.competencia").value(YearMonth.now().minusMonths(1).toString()))
                .andExpect(jsonPath("$.indicadores", hasSize(4)))
                .andExpect(jsonPath("$.indicadores[0].codigo").value("TAXA_POUPANCA"))
                .andExpect(jsonPath("$.indicadores[0].valor").value(40.0))
                .andExpect(jsonPath("$.indicadores[0].unidade").value("PERCENTUAL"))
                .andExpect(jsonPath("$.indicadores[0].classificacao").value("SAUDAVEL"))
                .andExpect(jsonPath("$.indicadores[1].codigo").value("COMPROMETIMENTO_FIXOS"))
                .andExpect(jsonPath("$.indicadores[1].valor").value(50.0))
                .andExpect(jsonPath("$.indicadores[1].classificacao").value("SAUDAVEL"))
                .andExpect(jsonPath("$.indicadores[2].codigo").value("COMPROMETIMENTO_DIVIDAS"))
                .andExpect(jsonPath("$.indicadores[2].valor").value(20.0))
                .andExpect(jsonPath("$.indicadores[2].classificacao").value("SAUDAVEL"))
                // saldo acumulado 2.000 ÷ média de despesas 3.000 (1 mês com lançamentos) = 0,67
                .andExpect(jsonPath("$.indicadores[3].codigo").value("RESERVA_EMERGENCIA"))
                .andExpect(jsonPath("$.indicadores[3].valor").value(0.67))
                .andExpect(jsonPath("$.indicadores[3].unidade").value("MESES"))
                .andExpect(jsonPath("$.indicadores[3].classificacao").value("CRITICO"))
                .andExpect(jsonPath("$.score").value(75.0))
                .andExpect(jsonPath("$.classificacaoGeral").value("SAUDAVEL"));
    }

    @Test
    void competenciaInformadaEUsadaEMesSemReceitaFicaCritico() throws Exception {
        String token = usuarioComMesFechado();
        YearMonth vazio = YearMonth.now().minusMonths(5);

        mockMvc.perform(get("/api/v1/saude-financeira?competencia=" + vazio).header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.competencia").value(vazio.toString()))
                .andExpect(jsonPath("$.indicadores[0].valor").value(nullValue()))
                .andExpect(jsonPath("$.indicadores[0].classificacao").value("CRITICO"))
                .andExpect(jsonPath("$.indicadores[1].valor").value(nullValue()))
                .andExpect(jsonPath("$.indicadores[2].valor").value(nullValue()))
                .andExpect(jsonPath("$.classificacaoGeral").value("CRITICO"));
    }

    @Test
    void competenciaInvalidaRetorna400ESemTokenRetorna401EUsuarioNaoVeDadosDeOutro() throws Exception {
        String token = usuarioComMesFechado();
        String outro = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/saude-financeira?competencia=2026-13").header(AUTH, token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/saude-financeira")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/saude-financeira").header(AUTH, outro))
                .andExpect(jsonPath("$.indicadores[0].valor").value(nullValue()))
                .andExpect(jsonPath("$.classificacaoGeral").value("CRITICO"));
    }
}
