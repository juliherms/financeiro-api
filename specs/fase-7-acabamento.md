# Fase 7 — Acabamento

Status: concluída (ver DoD e resultado do `verify` ao fim). Referências: PRD §12 (Fase 7) e §13 (DoD).

## Escopo

Sem novos endpoints. Entregas de qualidade e documentação para fechar a Definição de Pronto.

| Entrega | Onde |
|---|---|
| README (como rodar, variáveis, exemplos curl, endpoints, testes) | [README.md](../README.md) |
| Coleção de requisições para todos os endpoints do §8 | [requests.http](../requests.http) |
| Swagger/OpenAPI (springdoc) já configurado na Fase 0; agora verificado em teste | `OpenApiDocsIntegrationTest` |
| JaCoCo ≥ 80% de linhas em `br.com.financas.service.*` como **regra de build** | execução `check` no [pom.xml](../pom.xml) (falha o `verify`) |
| Teste de isolamento entre usuários A × B | `IsolamentoUsuariosIntegrationTest` |
| Teste ponta a ponta | `JornadaCompletaIntegrationTest` |
| Queries de agregação no PostgreSQL (feito antes, Fases 4–6) | `QueriesAgregacaoPostgresTest` |

## Testes novos

- **Isolamento:** usuário A cria categoria, lançamento, recorrência, parcelamento, orçamento e meta. B recebe 404 (nunca 403) em GET/PUT/PATCH/DELETE/quitar por id, não consegue usar categoria de A, suas listagens e resumo vêm vazios, e os dados de A permanecem intactos. Sem token → 401.
- **Jornada:** cadastro → login → saldo inicial → lançamento realizado → lançamento previsto efetivado → recorrência (materializada sob demanda) → parcelamento → orçamento → meta → resumo (receitas 6000, despesas 2400, saldo 3600, acumulado 4600) → série → projeção (3 cenários, saldo base do mês corrente coerente com o resumo) → alertas → saúde financeira.
- **OpenAPI:** 26 caminhos do contrato presentes em `/v3/api-docs`; Swagger UI e `/actuator/health` públicos.

## Decisões

- A regra do JaCoCo usa o contador `LINE` (cobertura de linhas) com `BUNDLE` filtrado por `br.com.financas.service.*`, mínimo 0,80. Na entrada da fase a cobertura de `service` era ≈ 99% de linhas, então a regra tem folga e protege contra regressão.
- Os testes novos usam `YearMonth.now()` (competência corrente do relógio real) porque a aplicação de teste usa o `Clock` real; os valores asseridos não dependem do dia do mês porque os lançamentos são criados com datas explícitas dentro do mês corrente e o saldo inicial fica na competência corrente.
- `requests.http` usa `{{login.response.body.accessToken}}` (IntelliJ HTTP Client / REST Client); os ids nos exemplos (`categoriaId`, `/1`) devem ser ajustados aos retornados por `GET /categorias` etc.

## DoD (§13)

- [x] Endpoints do §8 implementados e documentados no Swagger (teste).
- [x] Cobertura ≥ 80% em `service` (regra de build).
- [x] README com execução e exemplos.
- [x] Nenhum segredo versionado (`.env` ignorado; `.env.example` sem valores; dev usa segredo marcado como só-desenvolvimento).
- [x] Isolamento entre usuários em teste de integração.
- [x] `docker compose up --build` sobe app + PostgreSQL 16 (perfil `docker`): Flyway aplicou V1–V5, `/actuator/health` 200, registro (201), login, `/me`, `/resumos/{competencia}` e Swagger UI (200). Validado com credenciais descartáveis por variável de ambiente; stack derrubado com `down -v`.
- [x] RN01–RN07 e RF01–RF39 × testes: auditados (matriz abaixo).

## Auditoria RN/RF × testes

Método: leitura dos nomes de teste de `service/`, `integration/` e `scheduler/` contra cada requisito do PRD §3. Auditoria por nomes e cobertura, não por mutação.

| Requisitos | Cobertura principal |
|---|---|
| RF01, RF02, RF05 | `AuthServiceTest`, `AuthIntegrationTest` (registro, 409, senha fraca 400, login, `expiresIn` 3600, `/me`, 401) |
| RF03, RF04 | `AuthServiceTest.registrar…`, `AuthIntegrationTest.cadastroCriaCategoriasPadrao…`, `configuracaoPadraoECriadaNoCadastro` |
| RF06–RF08 | `CategoriaServiceTest`, `CategoriaIntegrationTest` (CRUD, unicidade case-insensitive, desativar/ativar) |
| RF09–RF16 | `LancamentoServiceTest`, `LancamentoIntegrationTest` (tipo herdado, natureza/status padrão, competência, filtros, ordenação, paginação, efetivar, edição de gerado) |
| RF17–RF22 | `RecorrenciaServiceTest`, `MaterializacaoRecorrenciaServiceTest`, `RecorrenciaIntegrationTest`, `RecorrenciaSchedulerTest` (job 01:00, idempotência, dia inexistente, alteração só em previstos não editados, encerrar) |
| RF23–RF26 | `ParcelamentoServiceTest`, `ParcelamentoIntegrationTest` (30/48 gera 19, descrição `(n/N)`, quitação, saldo devedor) |
| RF27, RF28 | `ResumoServiceTest`, `ResumoIntegrationTest`, `SaldoServiceTest` (limite de 36 meses) |
| RF29–RF31 | `ProjecaoServiceTest` (exemplo do §5.3, confiabilidade), `ProjecaoIntegrationTest` |
| RF32 | `AuthIntegrationTest.atualizarConfiguracaoPersisteEValidaFaixas` |
| RF33–RF35 | `OrcamentoServiceTest`, `OrcamentoIntegrationTest` (vigência, limiares DENTRO/ATENCAO/ESTOURADO) |
| RF36, RF37 | `MetaServiceTest`, `MetaIntegrationTest` |
| RF38 | `AlertaServiceTest`, `AlertaSaudeIntegrationTest` |
| RF39 | `SaudeFinanceiraServiceTest`, `AlertaSaudeIntegrationTest` |
| RN01 | validação `@Positive` nos requests (testes `…ValidaCampos…` / `…Retorna400`) |
| RN02 | **lacuna encontrada e fechada:** `DinheiroTest` (escala 2, HALF_EVEN, percentual); `valoresDeLancamentoGeradoUsamEscala2` |
| RN03 | exclusão de CANCELADO em `ResumoIntegrationTest`, `QueriesAgregacaoPostgresTest`, `SaldoServiceTest` |
| RN04 | `IsolamentoUsuariosIntegrationTest` + 404 de outro usuário em cada `*IntegrationTest` |
| RN05 | `…CategoriaInativa…` em Lancamento, Recorrencia, Parcelamento e Orcamento |
| RN06 | receitas FIXAS/VARIÁVEIS: `receitaRecorrenteGeraReceitaPrevista`, `SaldoServiceTest.movimentoSeparaPorNatureza…`, `ProjecaoServiceTest.receitasVariaveis…` |
| RN07 | `SaudeFinanceiraServiceTest.semCompetenciaUsaOUltimoMesFechado`, `ProjecaoServiceTest.mediaDivide…MesesFechados` |

Limitações: RN01 não tem um teste único nomeado; é garantida por validação em cada request. RN03 em projeção/metas é exercida via as mesmas queries (cobertas no PostgreSQL), sem teste dedicado por serviço.

## Resultado do `./mvnw verify`

290 testes, 0 falhas, 0 pulados (Docker ativo, inclusive `PostgresSchemaValidationTest` e `QueriesAgregacaoPostgresTest`), regra JaCoCo ≥ 80% atendida.
