# Fase 6 — Orçamento, metas, alertas e saúde financeira

Status: concluída (276 testes verdes, validadas no PostgreSQL, ver §7).

## 1. Escopo e endpoints

| Método | Rota | RF | Descrição |
|---|---|---|---|
| GET / POST | `/api/v1/orcamentos` | RF33 | Lista (filtro opcional `categoriaId`) / cria |
| PUT / DELETE | `/api/v1/orcamentos/{id}` | RF33 | Atualiza / remove (204) |
| GET / POST | `/api/v1/metas` | RF36 | Lista com progresso / cria |
| PUT / DELETE | `/api/v1/metas/{id}` | RF36 | Atualiza / remove (204) |
| GET | `/api/v1/alertas` | RF38 | Alertas calculados (não persistidos) |
| GET | `/api/v1/saude-financeira?competencia=YYYY-MM` | RF39 | Indicadores, score e classificação (padrão: último mês fechado) |

Além disso, `GET /resumos/{competencia}` passa a preencher `orcamentos` (RF27) com a situação dos orçamentos vigentes.

## 2. Regras

### Orçamento (RF33–RF35)
- Só categorias de **despesa** (422 `CATEGORIA_NAO_DESPESA`) e **ativas** (422 `CATEGORIA_INATIVA`; na atualização só é checado se a categoria mudar). Categoria de outro usuário → 404.
- Unicidade `(usuário, categoria, competenciaInicio)` → 409 `ORCAMENTO_DUPLICADO` (a atualização ignora o próprio registro).
- **Vigente** em um mês = o de maior `competenciaInicio ≤ mês` por categoria (RF34); vale até ser substituído. Meses anteriores ao primeiro orçamento não têm situação.
- **Gasto** = despesas REALIZADAS + PREVISTAS da categoria no mês (todas as naturezas; CANCELADO ignorado). A situação compara sem arredondar (`gasto×100` contra `limite×pct`): `DENTRO` < `percentualAlertaOrcamento` ≤ `ATENCAO` < 100% ≤ `ESTOURADO`. `percentualUsado` é exibido com 2 casas.
- A situação inclui orçamentos vigentes sem gasto no mês (0% DENTRO), ordenados por nome da categoria.

### Metas (RF36/RF37)
- `TAXA_POUPANCA` exige `percentualAlvo` (0,01–100); `VALOR_ACUMULADO` exige `valorAlvo > 0` e aceita `dataAlvo`. Faltando o campo do tipo → 422 `PERCENTUAL_ALVO_OBRIGATORIO` / `VALOR_ALVO_OBRIGATORIO`. Os campos do outro tipo são **descartados** ao gravar (trocar o tipo no PUT limpa os antigos).
- `ativa` omitida = true na criação e valor atual na atualização. Meta inativa vem com `progresso = null`.
- **Progresso** (calculado na leitura, também nas respostas de criação/atualização):
  - `TAXA_POUPANCA`: taxa do **mês corrente** = saldo do mês ÷ receitas (REALIZADO + PREVISTO); `percentualAtingido` = taxa ÷ alvo; `atingida` = taxa ≥ alvo; sem receitas → taxa `null`.
  - `VALOR_ACUMULADO`: `saldoAtual` = saldo acumulado até o mês corrente; `percentualAtingido` = saldo ÷ alvo (negativo se o saldo for); `competenciaPrevista` = mês corrente se já atingida, senão o 1º mês do cenário BASE com acumulado ≥ alvo (ou `null`). `situacao`: `INATINGIVEL_NO_HORIZONTE` (sem previsão), `ATRASADA` (mês previsto depois do mês da `dataAlvo`), senão `NO_PRAZO`.
- A projeção só é calculada se há meta de valor ativa ainda não atingida, e uma vez por listagem.

### Alertas (RF38)
Calculados a cada chamada para o mês corrente e o horizonte da configuração; `materializacao.garantir(usuarioId, null)` roda antes. Ordem: severidade (mais grave primeiro), competência, código. Mensagens em pt-BR (valores em R$, datas `dd/MM/yyyy`, meses `MM/yyyy`).

| Código | Regra aplicada | Severidade | Referência |
|---|---|---|---|
| `SALDO_MENSAL_NEGATIVO_PROJETADO` | `saldoMes < 0` no BASE, um alerta por mês | ALTA | — |
| `SALDO_ACUMULADO_NEGATIVO_PROJETADO` | `saldoAcumulado < 0` no BASE, um por mês | CRITICA | — |
| `RISCO_CENARIO_PESSIMISTA` | acumulado negativo no PESSIMISTA **e não** negativo no BASE no mesmo mês | MEDIA | — |
| `ORCAMENTO_ATENCAO` / `ORCAMENTO_ESTOURADO` | situação do orçamento vigente no mês corrente | BAIXA / ALTA | categoria |
| `ENDIVIDAMENTO_ELEVADO` | dívidas ÷ receita do mês corrente > `financas.saude.dividas.saudavel-max` (30%) | ALTA | — |
| `META_ATRASADA` | meta de valor ativa com situação `ATRASADA` | MEDIA | meta |
| `LANCAMENTO_VENCIDO` | despesa PREVISTA com data < hoje (um alerta por lançamento, competência do lançamento) | MEDIA | lançamento |

### Saúde financeira (RF39, PRD §5.4)
- Indicadores (`valor` com 2 casas), nesta ordem: `TAXA_POUPANCA`, `COMPROMETIMENTO_FIXOS`, `COMPROMETIMENTO_DIVIDAS` (todos `PERCENTUAL`) e `RESERVA_EMERGENCIA` (`MESES`). Limites vêm de `SaudeFinanceiraProperties` (`financas.saude`), nunca hardcoded.
- Taxa de poupança classifica por mínimo (≥ saudável; ≥ atenção); fixos e dívidas por máximo (≤ saudável; ≤ atenção); reserva por mínimo. Os limites do PRD são respeitados (ex.: fixos 50% = SAUDAVEL, 50,01% = ATENCAO).
- Receitas = 0: os três percentuais ficam `null` e `CRITICO`.
- **Reserva** = saldo acumulado da competência ÷ média mensal das despesas dos últimos K meses (K = `mesesMediaVariaveis`) terminando na competência, dividida pelos meses desse intervalo com lançamentos. Sem despesas no período: `valor = null`, SAUDAVEL se o saldo > 0, senão CRITICO.
- `score` = Σ pontos (SAUDAVEL 2, ATENCAO 1, CRITICO 0) × 100 ÷ 8; geral: `≥ 75` SAUDAVEL, `≥ 40` ATENCAO, senão CRITICO.
- Competência padrão = mês anterior ao corrente (RN07); a materialização das recorrências é garantida como no resumo.

## 3. Modelo e persistência

Tabelas `orcamento` e `meta` já existiam na V5 (sem migração nova). Novas queries em `LancamentoRepository`:
- `somarDespesasDeDividas(usuarioId, competencia)` — soma de despesas (não canceladas) de categorias com `divida = true`; `null` sem registros.
- `findByUsuarioIdAndTipoAndStatusAndDataBeforeOrderByDataAscIdAsc` — base do alerta de vencidos.

`OrcamentoRepository`: derived queries com `@EntityGraph(categoria)`, incluindo `findByUsuarioIdAndCompetenciaInicioLessThanEqual` (candidatos a vigente; o maior início por categoria é escolhido em memória) e as de unicidade. `MetaRepository`: por id+usuário e lista por nome.

## 4. Estrutura de código

- Entidades `Orcamento`, `Meta`; enums `TipoMeta`, `SituacaoMeta`, `Severidade`, `CodigoAlerta`, `ReferenciaTipo`, `Classificacao`, `CodigoIndicador`, `UnidadeIndicador`.
- Services: `OrcamentoService` (CRUD + `situacoes`, com sobrecarga que recebe os totais do mês já carregados), `MetaService` (CRUD + `listar(usuarioId, projecaoOpcional)`), `SaudeFinanceiraService` (`obter`, `percentualDeDividas`), `AlertaService`. `ResumoService` agora depende de `OrcamentoService`.
- Controllers: `OrcamentoController`, `MetaController`, `AlertaController`, `SaudeFinanceiraController`.
- DTOs: `OrcamentoRequest/Response`, `MetaRequest/Response/ProgressoResponse`, `AlertaResponse`, `IndicadorSaudeResponse`, `SaudeFinanceiraResponse`; mappers MapStruct `OrcamentoMapper`, `MetaMapper` (recebe o progresso como segundo parâmetro).

## 5. Testes (+76)

- Unitários (Mockito + `Clock.fixed` 2026-12-06): `OrcamentoServiceTest` (13: CRUD, 422/409/404, vigente por maior início, limiares DENTRO/ATENCAO/ESTOURADO, percentual de alerta configurável, categoria sem gasto), `MetaServiceTest` (15: campos por tipo, progresso de taxa e de valor, NO_PRAZO/ATRASADA/INATINGIVEL, já atingida sem projetar, inativa, projeção reaproveitada), `SaudeFinanceiraServiceTest` (9: exemplo do PRD → 16,30 / 47 / 15 / 0,30, score 62,5 ATENCAO; receita zero; limites inclusivos; reserva sem despesas; score 0 e 100), `AlertaServiceTest` (11: cada um dos 8 códigos, ordenação, ausência de risco pessimista quando o BASE já é negativo), +1 em `ResumoServiceTest`.
- Integração (H2; datas relativas ao mês corrente quando dependem de "hoje"): `OrcamentoIntegrationTest` (10, incluindo situação no resumo mês a mês com troca de vigência), `MetaIntegrationTest` (9), `AlertaSaudeIntegrationTest` (8: alertas ordenados por severidade, endividamento, meta atrasada, isolamento, saúde padrão/competência informada/receita zero, 400, 401).

## 6. Decisões e desvios em relação ao PRD

- Metas de valor comparam **mês** previsto × mês da `dataAlvo` (a previsão tem granularidade mensal); por isso o campo é `competenciaPrevista`, não uma data.
- `TAXA_POUPANCA` avalia o mês corrente com REALIZADO + PREVISTO (o PRD diz só "taxa real do mês").
- Alertas de saldo/risco são emitidos **por mês** do horizonte (até 24 + 24 itens), não agregados.
- Limite de `ENDIVIDAMENTO_ELEVADO` reutiliza `financas.saude.dividas.saudavel-max` (30%), evitando um segundo parâmetro.
- Reserva de emergência: janela de K meses termina na própria competência (não no "hoje"), e divide pelos meses com lançamentos (consistente com a projeção §5.3). Caso sem despesas é uma decisão nossa (PRD omisso).
- Remoção de orçamento e de meta é física (sem histórico), conforme o PRD (`DELETE → 204`).
- `LANCAMENTO_VENCIDO` considera apenas despesas; receitas previstas atrasadas não alertam.

## 7. Pendências

Resolvido em 2026-12-06: `./mvnw verify` com Docker ativo passou (276 testes, 0 pulados); o `PostgresSchemaValidationTest` rodou no PostgreSQL 16 (migrações, `ddl-auto=validate` e parse das `@Query` na inicialização). A execução das queries de agregação com dados reais é coberta por `QueriesAgregacaoPostgresTest` (5 testes, Testcontainers): agrupamento, `between` sobre `CHAR(7)`, exclusão de CANCELADO, soma de dívidas e isolamento por usuário.

## 8. Pontos para a Fase 7

- Revisar o Swagger (anotar os novos endpoints) e adicionar exemplos ao `requests.http`/README (orçamento, metas, alertas, saúde).
- Meta de JaCoCo ≥ 80% em `service`: os services novos têm testes unitários e de integração; confirmar o relatório e ligar a regra no build.
- Teste ponta a ponta (registrar → login → lançar → resumo → projeção → alertas) e varredura de isolamento A×B incluindo orçamentos e metas (já cobertos individualmente).
