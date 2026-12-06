package br.com.financas.integration;

import static org.hamcrest.Matchers.hasSize;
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

class ResumoIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private Map<String, Object> lanc(long categoriaId, String descricao, Object valor, String data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("descricao", descricao);
        m.put("valor", valor);
        m.put("data", data);
        m.put("categoriaId", categoriaId);
        return m;
    }

    private Map<String, Object> variavel(Map<String, Object> m) {
        m.put("natureza", "VARIAVEL");
        return m;
    }

    private Map<String, Object> fixa(Map<String, Object> m) {
        m.put("natureza", "FIXA");
        return m;
    }

    private Map<String, Object> previsto(Map<String, Object> m) {
        m.put("status", "PREVISTO");
        return m;
    }

    private void configurar(String token, double saldoInicial, String competencia) throws Exception {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("saldoInicial", saldoInicial);
        c.put("competenciaSaldoInicial", competencia);
        c.put("mesesMediaVariaveis", 6);
        c.put("horizonteProjecaoMeses", 12);
        c.put("incluirReceitasVariaveisNaProjecao", false);
        c.put("ajusteOtimistaPercentual", 10);
        c.put("ajustePessimistaPercentual", 10);
        c.put("percentualAlertaOrcamento", 80);
        mockMvc.perform(put("/api/v1/configuracao").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(c)))
                .andExpect(status().isOk());
    }

    /** 2025-01: salário 6000 (REALIZADO), aluguel 1800, mercado 700 (variável), academia 120 (PREVISTO), 1 cancelado. */
    private String cenarioJaneiro(double saldoInicial) throws Exception {
        String token = novoUsuarioComToken();
        configurar(token, saldoInicial, "2025-01");
        long salario = categoriaId(token, "Salário");
        long moradia = categoriaId(token, "Aluguel");
        long alimentacao = categoriaId(token, "Alimentação");
        criarLancamento(token, lanc(salario, "Salário", 6000, "2025-01-05"));
        criarLancamento(token, lanc(moradia, "Aluguel", 1800, "2025-01-10"));
        criarLancamento(token, variavel(lanc(alimentacao, "Mercado", 700, "2025-01-15")));
        criarLancamento(token, fixa(previsto(lanc(alimentacao, "Academia", 120, "2025-01-20"))));
        long cancelado = criarLancamento(token, lanc(alimentacao, "Descartado", 999, "2025-01-25"))
                .get("id").asLong();
        mockMvc.perform(patch("/api/v1/lancamentos/" + cancelado + "/cancelar").header(AUTH, token))
                .andExpect(status().is2xxSuccessful());
        return token;
    }

    @Test
    void resumoMensalAgregaTotaisIgnoraCanceladoECalculaSaldos() throws Exception {
        String token = cenarioJaneiro(1500);

        mockMvc.perform(get("/api/v1/resumos/2025-01").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.competencia").value("2025-01"))
                .andExpect(jsonPath("$.receitas.total").value(6000.0))
                .andExpect(jsonPath("$.receitas.fixas").value(6000.0))
                .andExpect(jsonPath("$.receitas.variaveis").value(0.0))
                .andExpect(jsonPath("$.despesas.total").value(2620.0))
                .andExpect(jsonPath("$.despesas.fixas").value(1920.0))
                .andExpect(jsonPath("$.despesas.variaveis").value(700.0))
                .andExpect(jsonPath("$.despesas.realizado").value(2500.0))
                .andExpect(jsonPath("$.despesas.previsto").value(120.0))
                .andExpect(jsonPath("$.saldoMes").value(3380.0))
                .andExpect(jsonPath("$.saldoMesRealizado").value(3500.0))
                .andExpect(jsonPath("$.saldoAcumulado").value(4880.0))
                .andExpect(jsonPath("$.orcamentos", hasSize(0)));
    }

    @Test
    void porCategoriaOrdenaDespesasPorValorEPercentualSobreDespesas() throws Exception {
        String token = cenarioJaneiro(0);

        mockMvc.perform(get("/api/v1/resumos/2025-01").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.porCategoria", hasSize(4)))
                .andExpect(jsonPath("$.porCategoria[0].nome").value("Aluguel"))
                .andExpect(jsonPath("$.porCategoria[0].valor").value(1800.0))
                .andExpect(jsonPath("$.porCategoria[0].percentualDespesas").value(68.7))
                .andExpect(jsonPath("$.porCategoria[1].nome").value("Alimentação"))
                .andExpect(jsonPath("$.porCategoria[1].natureza").value("VARIAVEL"))
                .andExpect(jsonPath("$.porCategoria[1].percentualDespesas").value(26.72))
                .andExpect(jsonPath("$.porCategoria[2].valor").value(120.0))
                .andExpect(jsonPath("$.porCategoria[2].percentualDespesas").value(4.58))
                .andExpect(jsonPath("$.porCategoria[3].nome").value("Salário"))
                .andExpect(jsonPath("$.porCategoria[3].tipo").value("RECEITA"))
                .andExpect(jsonPath("$.porCategoria[3].percentualDespesas").doesNotExist());
    }

    @Test
    void saldoInicialNegativoEAcumuladoDeMesesAnterioresACompetenciaInicial() throws Exception {
        String token = novoUsuarioComToken();
        configurar(token, -1000, "2025-02");
        criarLancamento(token, lanc(categoriaId(token, "Salário"), "Salário", 9999, "2025-01-05"));
        criarLancamento(token, lanc(categoriaId(token, "Salário"), "Salário", 800, "2025-02-05"));
        criarLancamento(token, lanc(categoriaId(token, "Aluguel"), "Aluguel", 100, "2025-03-05"));

        mockMvc.perform(get("/api/v1/resumos/2025-01").header(AUTH, token))
                .andExpect(jsonPath("$.saldoAcumulado").value(-1000.0));
        mockMvc.perform(get("/api/v1/resumos/2025-02").header(AUTH, token))
                .andExpect(jsonPath("$.saldoAcumulado").value(-200.0));
        mockMvc.perform(get("/api/v1/resumos/2025-03").header(AUTH, token))
                .andExpect(jsonPath("$.saldoAcumulado").value(-300.0));
    }

    @Test
    void mesSemLancamentosRetornaZerosEMantemOAcumulado() throws Exception {
        String token = cenarioJaneiro(1500);

        mockMvc.perform(get("/api/v1/resumos/2025-06").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receitas.total").value(0.0))
                .andExpect(jsonPath("$.despesas.total").value(0.0))
                .andExpect(jsonPath("$.saldoMes").value(0.0))
                .andExpect(jsonPath("$.saldoAcumulado").value(4880.0))
                .andExpect(jsonPath("$.porCategoria", hasSize(0)));
    }

    @Test
    void resumoMaterializaRecorrenciasSobDemanda() throws Exception {
        String token = novoUsuarioComToken();
        configurar(token, 0, "2025-01");
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("descricao", "Internet");
        rec.put("categoriaId", categoriaId(token, "Aluguel"));
        rec.put("valor", 100);
        rec.put("diaVencimento", 31);
        rec.put("competenciaInicio", YearMonth.of(2025, 2).toString());
        rec.put("competenciaFim", YearMonth.of(2025, 4).toString());
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(rec)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/resumos/2025-03").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.despesas.total").value(100.0))
                .andExpect(jsonPath("$.despesas.fixas").value(100.0));

        JsonNode lancamentos = listarLancamentos(token, "competencia=2025-03").get("conteudo");
        org.assertj.core.api.Assertions.assertThat(lancamentos).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(lancamentos.get(0).get("data").asText())
                .isEqualTo(LocalDate.of(2025, 3, 31).toString());
    }

    @Test
    void serieMensalAcumulaMesAMesEPreencheMesesVazios() throws Exception {
        String token = cenarioJaneiro(1500);
        criarLancamento(token, lanc(categoriaId(token, "Salário"), "Bônus", 500, "2025-03-05"));

        mockMvc.perform(get("/api/v1/resumos?de=2025-01&ate=2025-03").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].competencia").value("2025-01"))
                .andExpect(jsonPath("$[0].receitas").value(6000.0))
                .andExpect(jsonPath("$[0].despesas").value(2620.0))
                .andExpect(jsonPath("$[0].saldoMes").value(3380.0))
                .andExpect(jsonPath("$[0].saldoAcumulado").value(4880.0))
                .andExpect(jsonPath("$[1].competencia").value("2025-02"))
                .andExpect(jsonPath("$[1].saldoMes").value(0.0))
                .andExpect(jsonPath("$[1].saldoAcumulado").value(4880.0))
                .andExpect(jsonPath("$[2].saldoMes").value(500.0))
                .andExpect(jsonPath("$[2].saldoAcumulado").value(5380.0));
    }

    @Test
    void serieAceita36MesesERejeitaMaisDeLimiteEIntervaloInvertido() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/resumos?de=2024-01&ate=2026-12").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(36)));
        mockMvc.perform(get("/api/v1/resumos?de=2024-01&ate=2027-01").header(AUTH, token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("INTERVALO_MUITO_LONGO"));
        mockMvc.perform(get("/api/v1/resumos?de=2025-05&ate=2025-04").header(AUTH, token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("INTERVALO_INVALIDO"));
    }

    @Test
    void parametrosAusentesOuInvalidosRetornam400() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/resumos?de=2025-01").header(AUTH, token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/resumos/2025-13").header(AUTH, token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mockMvc.perform(get("/api/v1/resumos/2025-01")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/resumos?de=2025-01&ate=2025-02")).andExpect(status().isUnauthorized());
    }

    @Test
    void resumoDeUmUsuarioNaoEnxergaLancamentosDeOutro() throws Exception {
        cenarioJaneiro(1500);
        String outro = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/resumos/2025-01").header(AUTH, outro))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receitas.total").value(0.0))
                .andExpect(jsonPath("$.despesas.total").value(0.0))
                .andExpect(jsonPath("$.porCategoria", hasSize(0)));
    }
}
