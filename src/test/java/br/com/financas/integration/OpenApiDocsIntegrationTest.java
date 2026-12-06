package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** DoD §13: todos os endpoints do §8 estão documentados e o Swagger é público. */
class OpenApiDocsIntegrationTest extends AbstractApiTest {

    @Test
    void todosOsEndpointsDoContratoEstaoNoOpenApi() throws Exception {
        String corpo = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode paths = objectMapper.readTree(corpo).get("paths");

        List<String> esperados = List.of(
                "/api/v1/auth/registrar", "/api/v1/auth/login", "/api/v1/me", "/api/v1/configuracao",
                "/api/v1/categorias", "/api/v1/categorias/{id}", "/api/v1/categorias/{id}/desativar",
                "/api/v1/categorias/{id}/ativar", "/api/v1/lancamentos", "/api/v1/lancamentos/{id}",
                "/api/v1/lancamentos/{id}/efetivar", "/api/v1/lancamentos/{id}/cancelar",
                "/api/v1/recorrencias", "/api/v1/recorrencias/{id}", "/api/v1/parcelamentos",
                "/api/v1/parcelamentos/{id}", "/api/v1/parcelamentos/{id}/quitar",
                "/api/v1/resumos/{competencia}", "/api/v1/resumos", "/api/v1/projecoes",
                "/api/v1/orcamentos", "/api/v1/orcamentos/{id}", "/api/v1/metas", "/api/v1/metas/{id}",
                "/api/v1/alertas", "/api/v1/saude-financeira");

        for (String caminho : esperados) {
            assertThat(paths.has(caminho)).as("OpenAPI deve documentar %s", caminho).isTrue();
        }
    }

    @Test
    void swaggerUiEHealthSaoPublicos() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
