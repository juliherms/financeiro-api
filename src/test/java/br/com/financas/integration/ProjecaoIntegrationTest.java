package br.com.financas.integration;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.contains;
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
class ProjecaoIntegrationTest extends AbstractApiTest {

    private static final String AUTH = HttpHeaders.AUTHORIZATION;

    private void configurar(String token, double saldoInicial, YearMonth competencia, boolean receitasVariaveis)
            throws Exception {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("saldoInicial", saldoInicial);
        c.put("competenciaSaldoInicial", competencia.toString());
        c.put("mesesMediaVariaveis", 3);
        c.put("horizonteProjecaoMeses", 12);
        c.put("incluirReceitasVariaveisNaProjecao", receitasVariaveis);
        c.put("ajusteOtimistaPercentual", 10);
        c.put("ajustePessimistaPercentual", 15);
        c.put("percentualAlertaOrcamento", 80);
        mockMvc.perform(put("/api/v1/configuracao").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(c)))
                .andExpect(status().isOk());
    }

    private void recorrencia(String token, String categoria, String descricao, int valor, YearMonth inicio)
            throws Exception {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("descricao", descricao);
        r.put("categoriaId", categoriaId(token, categoria));
        r.put("valor", valor);
        r.put("diaVencimento", 5);
        r.put("competenciaInicio", inicio.toString());
        mockMvc.perform(post("/api/v1/recorrencias").header(AUTH, token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(r)))
                .andExpect(status().isCreated());
    }

    private void mercado(String token, YearMonth competencia, int valor) throws Exception {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("descricao", "Mercado");
        l.put("valor", valor);
        l.put("data", competencia.atDay(10).toString());
        l.put("categoriaId", categoriaId(token, "Alimentação"));
        l.put("natureza", "VARIAVEL");
        criarLancamento(token, l);
    }

    /**
     * Saldo inicial 1000 em (atual − 3); mercado variável de 600 nos 3 meses fechados; salário 5000 e
     * aluguel 1000 recorrentes desde o mês corrente (materializados em atual e atual + 1, virtuais depois).
     */
    private String cenario() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        configurar(token, 1000, atual.minusMonths(3), false);
        for (int i = 1; i <= 3; i++) {
            mercado(token, atual.minusMonths(i), 600);
        }
        recorrencia(token, "Salário", "Salário", 5000, atual);
        recorrencia(token, "Aluguel", "Aluguel", 1000, atual);
        return token;
    }

    @Test
    void projetaTresCenariosSemContarEmDobroRecorrenciasMaterializadasEVirtuais() throws Exception {
        String token = cenario();
        YearMonth atual = YearMonth.now();

        mockMvc.perform(get("/api/v1/projecoes?meses=4").header(AUTH, token))
                .andExpect(status().isOk())
                // 1000 − 3 × 600 = −800 até o mês anterior
                .andExpect(jsonPath("$.saldoAcumuladoInicial").value(-800.0))
                .andExpect(jsonPath("$.parametros.mesesMediaVariaveis").value(3))
                .andExpect(jsonPath("$.parametros.incluirReceitasVariaveis").value(false))
                .andExpect(jsonPath("$.cenarios.BASE", hasSize(4)))
                .andExpect(jsonPath("$.cenarios.BASE[0].competencia").value(atual.toString()))
                .andExpect(jsonPath("$.cenarios.BASE[0].receitasFixas").value(5000.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].despesasFixas").value(1000.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].despesasVariaveis").value(600.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].saldoMes").value(3400.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].saldoAcumulado").value(2600.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].confiabilidade").value("ALTA"))
                // mês +3 só tem recorrência virtual: mesmo valor
                .andExpect(jsonPath("$.cenarios.BASE[3].receitasFixas").value(5000.0))
                .andExpect(jsonPath("$.cenarios.BASE[3].despesasFixas").value(1000.0))
                .andExpect(jsonPath("$.cenarios.BASE[3].saldoAcumulado").value(12800.0))
                .andExpect(jsonPath("$.cenarios.OTIMISTA[0].despesasVariaveis").value(540.0))
                .andExpect(jsonPath("$.cenarios.OTIMISTA[0].saldoMes").value(3460.0))
                .andExpect(jsonPath("$.cenarios.PESSIMISTA[0].despesasVariaveis").value(690.0))
                .andExpect(jsonPath("$.cenarios.PESSIMISTA[0].saldoMes").value(3310.0))
                .andExpect(jsonPath("$.resumo.menorSaldoAcumuladoBase.competencia").value(atual.toString()))
                .andExpect(jsonPath("$.resumo.menorSaldoAcumuladoBase.valor").value(2600.0))
                .andExpect(jsonPath("$.resumo.mesesComSaldoNegativoBase", hasSize(0)))
                .andExpect(jsonPath("$.geradoEm").exists());
    }

    @Test
    void projecaoNaoPersisteNadaNemMaterializaRecorrencias() throws Exception {
        String token = cenario();
        YearMonth distante = YearMonth.now().plusMonths(5);

        mockMvc.perform(get("/api/v1/projecoes?meses=12").header(AUTH, token)).andExpect(status().isOk());

        org.assertj.core.api.Assertions
                .assertThat(listarLancamentos(token, "competencia=" + distante).get("conteudo")).isEmpty();
    }

    @Test
    void semMesesUsaOHorizonteDaConfiguracao() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/projecoes").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cenarios.BASE", hasSize(12)))
                .andExpect(jsonPath("$.cenarios.BASE[0].confiabilidade").value("BAIXA"))
                .andExpect(jsonPath("$.cenarios.BASE[0].saldoMes").value(0.0));
    }

    @Test
    void saldoNegativoApareceNoResumoDoCenarioBase() throws Exception {
        String token = novoUsuarioComToken();
        YearMonth atual = YearMonth.now();
        configurar(token, 500, atual.minusMonths(1), false);
        recorrencia(token, "Aluguel", "Aluguel", 400, atual);

        mockMvc.perform(get("/api/v1/projecoes?meses=3").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cenarios.BASE[0].saldoAcumulado").value(100.0))
                .andExpect(jsonPath("$.cenarios.BASE[2].saldoAcumulado").value(-700.0))
                .andExpect(jsonPath("$.resumo.menorSaldoAcumuladoBase.valor").value(-700.0))
                .andExpect(jsonPath("$.resumo.mesesComSaldoNegativoBase",
                        contains(atual.plusMonths(1).toString(), atual.plusMonths(2).toString())));
    }

    @Test
    void mesesForaDaFaixaRetornam400() throws Exception {
        String token = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/projecoes?meses=0").header(AUTH, token)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/projecoes?meses=25").header(AUTH, token)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/projecoes?meses=abc").header(AUTH, token)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/projecoes?meses=24").header(AUTH, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cenarios.BASE", hasSize(24)));
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mockMvc.perform(get("/api/v1/projecoes")).andExpect(status().isUnauthorized());
    }

    @Test
    void projecaoDeUmUsuarioNaoEnxergaDadosDeOutro() throws Exception {
        cenario();
        String outro = novoUsuarioComToken();

        mockMvc.perform(get("/api/v1/projecoes?meses=2").header(AUTH, outro))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cenarios.BASE[0].receitasFixas").value(0.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].despesasVariaveis").value(0.0))
                .andExpect(jsonPath("$.cenarios.BASE[0].confiabilidade").value("BAIXA"));
    }
}
