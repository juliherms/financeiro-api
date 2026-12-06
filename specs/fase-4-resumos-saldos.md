# Fase 4 — Resumos e saldos

Status: concluída (176 testes verdes, validadas no PostgreSQL, ver §7).

## 1. Escopo e endpoints

| Método | Rota | RF | Descrição |
|---|---|---|---|
| GET | `/api/v1/resumos/{competencia}` | RF27 | Resumo de um mês (`YYYY-MM`) |
| GET | `/api/v1/resumos?de=YYYY-MM&ate=YYYY-MM` | RF28 | Série mês a mês, máx. 36 meses |

Ambos exigem JWT; o usuário vem sempre do token.

### Resposta de `/resumos/{competencia}` (`ResumoMensalResponse`)
`competencia`, `receitas` e `despesas` (`TotaisResponse`: `total`, `fixas`, `variaveis`, `realizado`, `previsto`), `saldoMes`, `saldoMesRealizado`, `saldoAcumulado`, `porCategoria[]` (`categoriaId`, `nome`, `tipo`, `natureza`, `valor`, `percentualDespesas`) e `orcamentos[]`.

### Resposta de `/resumos?de&ate` (`SerieMensalResponse[]`)
Uma linha por mês, **todos os meses do intervalo presentes** (zerados quando sem lançamentos): `competencia`, `receitas`, `despesas`, `saldoMes`, `saldoAcumulado`.

## 2. Regras

- Lançamentos `CANCELADO` são ignorados em todas as somas (RN03).
- `saldoMes` = receitas − despesas (REALIZADO + PREVISTO); `saldoMesRealizado` considera só REALIZADO.
- `saldoAcumulado(m)` = `saldoInicial` + Σ líquido de `competenciaSaldoInicial` até `m`.
  - Para `m` anterior a `competenciaSaldoInicial` o acumulado é **fixo em `saldoInicial`**; meses anteriores à competência inicial não entram na soma.
  - Saldo inicial negativo é aceito; o acumulado pode ser negativo.
- `percentualDespesas` = valor da linha ÷ total de despesas do mês (2 casas, `Dinheiro.percentual`); `null` para linhas de receita.
- `porCategoria` é agrupado por **categoria + natureza do lançamento** (uma categoria pode aparecer duas vezes, FIXA e VARIAVEL). Ordem: despesas primeiro, depois valor decrescente, depois nome.
- Série: `ate < de` → 422 `INTERVALO_INVALIDO`; mais de 36 meses (inclusive) → 422 `INTERVALO_MUITO_LONGO`. Parâmetro ausente ou `YYYY-MM` inválido → 400.
- Consulta de competência ≤ mês atual + 1 materializa antes as recorrências (RF19): `ResumoService.obter` chama `MaterializacaoRecorrenciaService.garantir`; a série chama o novo `garantirPeriodo(usuarioId, de, ate)` (limitado a mês atual + 1).
- `orcamentos` retorna lista vazia até a Fase 6.

## 3. Persistência

Sem migração nova. Três queries JPQL em `LancamentoRepository` com *constructor expression* para records de projeção (nenhuma entidade é carregada para somar):

- `somarPorCompetencia(usuarioId, de, ate)` → `TotalPorCompetencia` (competência × tipo × natureza × status).
- `somarPorTipo(usuarioId, de, ate)` → `TotalPorTipo`, usado para o acumulado em uma só query.
- `somarPorCategoria(usuarioId, competencia)` → `TotalPorCategoria`.

Todas filtram por `usuario_id` e excluem `CANCELADO`; o filtro por intervalo usa `between` sobre a competência `CHAR(7)`, que ordena corretamente em texto.

## 4. Estrutura de código

- `service/SaldoService` (somente leitura): records aninhados `Totais`, `MovimentoMensal`, `SaldoMensal`; métodos `movimentoPorMes`, `saldoAcumulado`, `serie`. Configuração ausente → 404.
- `service/ResumoService`: monta as respostas e valida o intervalo.
- `controller/ResumoController`.
- `repository/TotalPorCompetencia`, `TotalPorTipo`, `TotalPorCategoria`; `model/enums/SituacaoOrcamento` (usado na Fase 6).
- DTOs: `TotaisResponse`, `CategoriaResumoResponse`, `SituacaoOrcamentoResponse`, `ResumoMensalResponse`, `SerieMensalResponse`.

## 5. Testes (+31)

- `SaldoServiceTest` (11): buckets por natureza/status, meses zerados, acumulado com saldo inicial positivo/negativo, antes/depois da competência inicial, config ausente.
- `ResumoServiceTest` (8): exemplo numérico, chamada de `garantir` antes de agregar, ordenação e percentuais, limite de 36 meses (36 ok, 37 → 422), intervalo invertido sem efeitos colaterais.
- `MaterializacaoRecorrenciaServiceTest` (+2): `garantirPeriodo` respeita o limite mês atual + 1.
- `ResumoIntegrationTest` (10, H2): totais com cancelado ignorado, por categoria, saldo inicial negativo com competência inicial posterior, mês vazio, materialização sob demanda (dia 31 → último dia), série, limites 36/37, 400, 401, isolamento entre usuários.

## 6. Decisões e desvios em relação ao PRD

- Limite e ordem do intervalo da série respondem **422** (regra de negócio), não 400; 400 fica para parâmetros ausentes/malformados.
- Acumulado plano antes da `competenciaSaldoInicial` (o PRD não define esse caso).
- `porCategoria` por categoria + natureza, para refletir a divisão FIXA/VARIAVEL do mês.
- `orcamentos` vazio até a Fase 6.
- Performance: `garantirPeriodo` abre uma transação por mês (≤ 37 por chamada), cada uma barata quando não há recorrência a gerar; se a série ficar lenta, trocar por uma consulta única de meses faltantes.

## 7. Pendências

Resolvido em 2026-12-06: `./mvnw verify` com Docker ativo passou (276 testes, 0 pulados); o `PostgresSchemaValidationTest` rodou no PostgreSQL 16 (migrações, `ddl-auto=validate` e parse das `@Query` na inicialização). A execução das queries de agregação com dados reais é coberta por `QueriesAgregacaoPostgresTest` (5 testes, Testcontainers): agrupamento, `between` sobre `CHAR(7)`, exclusão de CANCELADO, soma de dívidas e isolamento por usuário.

## 8. Pontos para as próximas fases

- Fase 5: `ProjecaoService` pode reutilizar `SaldoService.saldoAcumulado` (parte do saldo real até o mês anterior) e `movimentoPorMes` para o histórico de variáveis; continua somente leitura.
- Fase 6: preencher `ResumoMensalResponse.orcamentos` com `SituacaoOrcamentoResponse` (REALIZADO + PREVISTO por categoria vs. limite vigente, `percentualAlertaOrcamento`); `SaudeFinanceiraService` e `AlertaService` podem usar `SaldoService`.
