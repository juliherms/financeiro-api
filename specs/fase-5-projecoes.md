# Fase 5 — Projeções e cenários

Status: concluída (200 testes verdes, validadas no PostgreSQL, ver §7).

## 1. Escopo e endpoints

| Método | Rota | RF | Descrição |
|---|---|---|---|
| GET | `/api/v1/projecoes?meses=N` | RF29–RF31 | Projeção a partir do mês corrente, com cenários BASE, OTIMISTA e PESSIMISTA |

`meses` é opcional (1–24); sem ele vale `horizonteProjecaoMeses` da configuração. Fora da faixa ou não numérico → 400; no service, horizonte inválido → 422 `HORIZONTE_INVALIDO` (defesa para chamadas internas das Fases 6).

### Resposta (`ProjecaoResponse`)
`geradoEm` (`OffsetDateTime`, do `Clock`), `saldoAcumuladoInicial`, `parametros` (`mesesMediaVariaveis`, `incluirReceitasVariaveis`, `ajusteOtimistaPct`, `ajustePessimistaPct`), `cenarios` (mapa `BASE|OTIMISTA|PESSIMISTA` → lista de `MesProjetadoResponse`: `competencia`, `receitasFixas`, `receitasVariaveis`, `despesasFixas`, `despesasVariaveis`, `saldoMes`, `saldoAcumulado`, `confiabilidade`) e `resumo` (`menorSaldoAcumuladoBase{competencia,valor}`, `mesesComSaldoNegativoBase[]`).

## 2. Algoritmo (PRD §5.3) e regras

Para cada mês de `atual` a `atual + N − 1`:

1. **Existentes:** lançamentos não cancelados (PREVISTO/REALIZADO), por tipo × natureza, com valor real (inclui parcelas e recorrências já materializadas).
2. **Recorrências virtuais:** recorrência ativa, vigente em `m`, com categoria ativa e **sem** lançamento em `m` (inclusive cancelado, que significa "o usuário descartou aquele mês"); entra com o valor da regra, sem persistir.
3. **Variáveis estimadas:** `media(categoria, tipo)` = Σ variáveis **REALIZADAS** nos K meses fechados (`atual−K … atual−1`) ÷ `K_disponível`, onde `K_disponível` = nº desses meses com qualquer lançamento não cancelado (máx. K). Estimativa do mês = `max(media − jáLançado(categoria, m), 0)`, com `jáLançado` = variáveis não canceladas (REALIZADO + PREVISTO) da categoria no mês.
   - Equivale ao PRD: mês corrente `max(media − jaLancado, 0)` adicional; meses futuros total = `max(media, lancadoPrevisto)`.
4. **Receitas variáveis estimadas:** idem, só com `incluirReceitasVariaveisNaProjecao = true`.
5. **Cenários** (só sobre a parcela **estimada**): BASE ×1; OTIMISTA despesas ×(1 − ajusteOtimista%); PESSIMISTA despesas ×(1 + ajustePessimista%) e receitas variáveis estimadas **zeradas**. Valores reais/virtuais nunca são ajustados.
6. **Saldo acumulado:** parte de `SaldoService.saldoAcumulado(atual − 1)` (real) e soma o `saldoMes` mês a mês. Antes de `competenciaSaldoInicial` o acumulado fica fixo (mesmo critério do `SaldoService`).

- **Confiabilidade** (RF31): `ALTA` ≥ 3 meses de histórico, `MEDIA` 1–2, `BAIXA` 0 — enum `Confiabilidade.paraHistorico`. É a mesma para todos os meses da projeção (depende só do histórico).
- Valores em `BigDecimal` escala 2 `HALF_EVEN`; o ajuste de cenário é aplicado sobre a soma estimada do mês e arredondado uma única vez.
- `ProjecaoService` é **somente leitura** (`@Transactional(readOnly = true)`): não chama a materialização.

## 3. Persistência

Sem migração. Novas queries em `LancamentoRepository` (agregadas no banco, filtradas por `usuario_id`, sem `CANCELADO`):

- `somarVariaveisPorCategoria(usuarioId, de, ate)` — variáveis por categoria × tipo × competência (todas as situações não canceladas).
- `somarVariaveisRealizadasPorCategoria(usuarioId, de, ate)` — idem, só REALIZADO (base das médias).
- `findRecorrenciaCompetencias(usuarioId, de, ate)` — pares (recorrência, competência) já materializados.

Total por projeção: 5 consultas fixas (totais por mês no horizonte, totais do histórico, variáveis realizadas, variáveis no horizonte — só se há média —, recorrências ativas e pares materializados) + 1 do saldo acumulado; independente do horizonte e do número de cenários (RNF03).

## 4. Estrutura de código

- `service/ProjecaoService` — passos pequenos: `valoresExistentesEVirtuais`, `historicoDeVariaveis`, `estimarVariaveis`, `projetarCenario`, `resumo`.
- `controller/ProjecaoController`.
- `model/enums/Cenario`, `Confiabilidade`.
- `repository/TotalVariavelCategoria`, `RecorrenciaCompetencia`.
- DTOs: `ProjecaoResponse`, `ParametrosProjecaoResponse`, `MesProjetadoResponse`, `ResumoProjecaoResponse`, `PontoSaldoResponse`.

## 5. Testes (+24)

- `ProjecaoServiceTest` (17, Mockito + `Clock.fixed` 2026-12-06): **exemplo numérico do §5.3 reproduzido** (12/2026 BASE +980 / acumulado 2.480, PESSIMISTA +650, OTIMISTA +1.200, 07/2027 BASE +1.880); acumulado mês a mês; `jaLançado` sem dupla contagem; lançado acima da média; média por `K_disponível`; sem histórico (BAIXA); confiabilidade ALTA/MEDIA/BAIXA; receitas variáveis (flag e PESSIMISTA zera só a estimada); recorrência já materializada, fora da vigência e com categoria inativa; acumulado fixo antes da competência inicial; resumo; parâmetros e `geradoEm`; horizonte padrão/limites; config ausente → 404.
- `ProjecaoIntegrationTest` (7, H2, datas relativas ao mês corrente): três cenários com recorrência materializada + virtual sem duplicar, não persiste nada, horizonte da configuração, saldo negativo no resumo, `meses` fora da faixa → 400, 401, isolamento entre usuários.

## 6. Decisões e desvios em relação ao PRD

- `mesesComSaldoNegativoBase` lista os meses com **saldo acumulado** negativo no BASE (o PRD não distingue acumulado de saldo do mês); o alerta de saldo mensal negativo (Fase 6) usa `saldoMes` direto da série.
- `jáLançado` considera REALIZADO + PREVISTO tanto no mês corrente quanto nos futuros (o PRD cita só "previsto" nos futuros, que na prática é o único existente neles).
- Recorrência cancelada num mês não é projetada de forma virtual nesse mês.
- Receitas variáveis reais já lançadas permanecem no PESSIMISTA; só a parcela estimada é zerada.
- Médias consideram só lançamentos REALIZADOS; `K_disponível` conta qualquer lançamento não cancelado do mês.

## 7. Pendências

Resolvido em 2026-12-06: `./mvnw verify` com Docker ativo passou (276 testes, 0 pulados); o `PostgresSchemaValidationTest` rodou no PostgreSQL 16 (migrações, `ddl-auto=validate` e parse das `@Query` na inicialização). A execução das queries de agregação com dados reais é coberta por `QueriesAgregacaoPostgresTest` (5 testes, Testcontainers): agrupamento, `between` sobre `CHAR(7)`, exclusão de CANCELADO, soma de dívidas e isolamento por usuário.

## 8. Pontos para as próximas fases

- Fase 6: `MetaService` (VALOR_ACUMULADO) usa a série BASE de `ProjecaoService.projetar(usuarioId, horizonte)` — primeiro mês com `saldoAcumulado ≥ alvo`; `AlertaService` usa BASE (`saldoMes < 0`, `saldoAcumulado < 0`) e PESSIMISTA (`RISCO_CENARIO_PESSIMISTA`); `ProjecaoService` continua sem escrita e pode ser chamado de dentro de outros services.
