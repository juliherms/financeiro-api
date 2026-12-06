package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Jornada ponta a ponta: cadastro → lançamentos → recorrência → parcelamento → resumo → projeção → metas/alertas/saúde. */
class JornadaCompletaIntegrationTest extends AbstractApiTest {

    private static final String BASE = "/api/v1";

    @Test
    void jornadaDoCadastroAteSaudeFinanceira() throws Exception {
        String auth = novoUsuarioComToken();
        YearMonth mes = YearMonth.now();
        long salario = categoriaId(auth, "Salário");
        long aluguel = categoriaId(auth, "Aluguel");

        definirSaldoInicial(auth, 1000.00, mes);

        criarLancamento(auth, Map.of("descricao", "Salário", "valor", 6000.00,
                "data", mes.atDay(1).toString(), "categoriaId", salario, "status", "REALIZADO"));
        JsonNode previsto = criarLancamento(auth, Map.of("descricao", "Aluguel", "valor", 1800.00,
                "data", mes.atDay(28).toString(), "categoriaId", aluguel, "status", "PREVISTO"));
        enviar(auth, patch(BASE + "/lancamentos/" + previsto.get("id").asLong() + "/efetivar"), Map.of());

        enviar(auth, post(BASE + "/recorrencias"), Map.of("descricao", "Internet", "categoriaId", aluguel,
                "valor", 100.00, "diaVencimento", 10, "competenciaInicio", mes.toString()));
        enviar(auth, post(BASE + "/parcelamentos"), Map.of("descricao", "Notebook", "categoriaId", aluguel,
                "valorParcela", 500.00, "totalParcelas", 4, "dataPrimeiraParcela", mes.atDay(15).toString()));
        enviar(auth, post(BASE + "/orcamentos"), Map.of("categoriaId", aluguel, "valorLimite", 3000.00,
                "competenciaInicio", mes.toString()));
        enviar(auth, post(BASE + "/metas"), Map.of("nome", "Poupar", "tipo", "TAXA_POUPANCA", "percentualAlvo", 20));

        JsonNode resumo = ler(auth, "/resumos/" + mes);
        assertThat(resumo.get("receitas").get("total").decimalValue()).isEqualByComparingTo("6000.00");
        // 1800 + 100 (recorrência materializada) + 500 (parcela 1/4)
        assertThat(resumo.get("despesas").get("total").decimalValue()).isEqualByComparingTo("2400.00");
        assertThat(resumo.get("saldoMes").decimalValue()).isEqualByComparingTo("3600.00");
        assertThat(resumo.get("saldoAcumulado").decimalValue()).isEqualByComparingTo("4600.00");

        assertThat(ler(auth, "/resumos?de=" + mes + "&ate=" + mes.plusMonths(2))).hasSize(3);

        JsonNode projecao = ler(auth, "/projecoes?meses=3");
        assertThat(projecao.get("cenarios").get("BASE")).hasSize(3);
        assertThat(projecao.get("cenarios").has("OTIMISTA")).isTrue();
        assertThat(projecao.get("cenarios").has("PESSIMISTA")).isTrue();
        BigDecimal base = projecao.get("cenarios").get("BASE").get(0).get("saldoAcumulado").decimalValue();
        assertThat(base).isEqualByComparingTo("4600.00");

        assertThat(ler(auth, "/orcamentos")).hasSize(1);
        assertThat(ler(auth, "/metas")).hasSize(1);
        assertThat(ler(auth, "/alertas").isArray()).isTrue();
        JsonNode saude = ler(auth, "/saude-financeira?competencia=" + mes);
        assertThat(saude.get("indicadores")).hasSize(4);
        assertThat(saude.hasNonNull("classificacaoGeral")).isTrue();
    }

    private void enviar(String auth, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                        Map<String, Object> corpo) throws Exception {
        mockMvc.perform(req.header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json(corpo)))
                .andExpect(status().is2xxSuccessful());
    }

    private JsonNode ler(String auth, String caminho) throws Exception {
        String r = mockMvc.perform(get(BASE + caminho).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(r);
    }
}
