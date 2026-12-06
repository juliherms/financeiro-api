# Fase 3 — Recorrências e parcelamentos

**Status:** concluída — verde em H2 e validada contra PostgreSQL 16 (o `PostgresSchemaValidationTest` cobre as novas entidades).
**PRD:** US04, US05, RF17–RF26, RN05
**Testes novos:** 75 (47 unitários + 27 de integração HTTP + 1 adicionado ao `LancamentoServiceTest`). Suíte total: 145 testes, 0 falhas, 0 erros, 0 ignorados.

## 1. Escopo entregue

| Item | Descrição |
|---|---|
| Recorrências | CRUD com exclusão lógica; materialização idempotente por job diário e sob demanda; propagação controlada de alterações (RF17–RF22) |
| Parcelamentos | Cadastro que gera as parcelas restantes, detalhe com saldo devedor e quitação antecipada (RF23–RF26) |

## 2. Endpoints (prefixo `/api/v1`, todos autenticados)

### Recorrências
| Método | Rota | Resultado |
|---|---|---|
| GET | `/recorrencias?ativa=` | 200, ordenadas por descrição |
| GET | `/recorrencias/{id}` | 200 |
| POST | `/recorrencias` | 201 |
| PUT | `/recorrencias/{id}` | 200 |
| DELETE | `/recorrencias/{id}` | 204 — encerra (exclusão lógica), idempotente |

**Corpo:** `descricao` (máx. 120), `categoriaId`, `valor` (> 0, 13+2), `diaVencimento` (1–31), `competenciaInicio` (`YYYY-MM`), e opcionais `competenciaFim`, `natureza`, `ativa`. Natureza omitida → padrão da categoria (criação) ou valor atual (atualização). `ativa` omitida → `true` (criação) ou valor atual (atualização). Frequência é sempre mensal (RF18).

### Parcelamentos
| Método | Rota | Resultado |
|---|---|---|
| GET | `/parcelamentos` | 200, lista sem parcelas (mais recentes primeiro) |
| GET | `/parcelamentos/{id}` | 200, detalhe |
| POST | `/parcelamentos` | 201, devolve o detalhe com as parcelas geradas |
| POST | `/parcelamentos/{id}/quitar` | 200, devolve o detalhe atualizado |

**Corpo de criação:** `descricao` (máx. **100**), `categoriaId` (de despesa), `valorParcela` (> 0), `totalParcelas` (1–600), `dataPrimeiraParcela`, e opcionais `parcelaInicial` (padrão 1; ≥ 1 e ≤ total) e `valorContratado` (informativo).
**Quitação:** `{ valorQuitacao?, data }` — `data` obrigatória; `valorQuitacao` opcional (> 0).

**Detalhe (RF26):** `{ parcelamento{...}, parcelasPagas, parcelasRestantes, valorPago, saldoDevedorEstimado, dataUltimaParcela, parcelas[], lancamentoQuitacao }`.

## 3. Regras de negócio

### Recorrências
| Regra | Comportamento |
|---|---|
| Materialização (RF19) | Gera um lançamento `PREVISTO` por competência, para recorrências **ativas**, **dentro do período** (início/fim inclusivos) e com **categoria ativa** |
| Dia inexistente (RF20) | Usa o último dia do mês (31/fev/2025 → 28; 31/fev/2024 → 29; 31/abr → 30) |
| Idempotência | Só cria o que falta; a unicidade `(recorrencia_id, competencia)` no banco é a garantia final |
| Ao criar | Materializa só o mês corrente e o seguinte (se dentro do período) |
| Job | `RecorrenciaScheduler`, cron `0 0 1 * * *` no fuso `financas.timezone`: mês corrente e seguinte de todo usuário com recorrência ativa; falha em um usuário não impede os demais |
| Sob demanda | `LancamentoService.listar` chama `MaterializacaoRecorrenciaService.garantir(usuarioId, competencia)`: com competência ≤ mês atual + 1 materializa aquela competência (inclusive meses passados, a partir do início da regra); sem filtro de competência garante mês corrente e seguinte; competência além de mês atual + 1 não materializa nada |
| Alterar (RF21) | Só `PREVISTO` com competência ≥ mês atual e `editado_manualmente = false` acompanham valor, descrição, natureza, categoria e dia. `REALIZADO` e meses passados nunca mudam. Previstos que ficam fora do novo período (fim antecipado, início adiado) são cancelados |
| Encerrar/desativar (RF22) | `ativa = false` e cancelamento de **todos** os `PREVISTO` futuros (inclusive os editados) |
| Reativar (`PUT` com `ativa = true`) | Restaura para `PREVISTO` os `CANCELADO` futuros **não editados**, sincroniza com a regra e materializa o mês corrente e o seguinte |
| Categoria | Deve estar ativa ao criar ou ao trocar de categoria (422 `CATEGORIA_INATIVA`); `competenciaFim < competenciaInicio` → 422 `PERIODO_INVALIDO` |

### Parcelamentos
| Regra | Comportamento |
|---|---|
| Geração (RF24) | `totalParcelas − parcelaInicial + 1` lançamentos `PREVISTO`, natureza `FIXA`, tipo `DESPESA`, descrição `"<desc> (n/N)"`, `numeroParcela = n`. Ex.: 30/48 → 19 parcelas (30…48) |
| Datas | `dataPrimeiraParcela.plusMonths(i)` calculado sempre a partir da data original (31/jan → 28/fev → 31/mar, sem derivar) |
| Categoria | Deve ser de despesa (422 `TIPO_INCOMPATIVEL`) e ativa (422 `CATEGORIA_INATIVA`, RN05); `parcelaInicial > total` → 422 `PARCELA_INICIAL_INVALIDA` |
| Detalhe (RF26) | Pagas = parcelas `REALIZADO`; restantes = parcelas `PREVISTO`; valor pago = soma dos `REALIZADO` do parcelamento (**inclui a quitação**); saldo devedor = restantes × `valorParcela`; última parcela = maior data entre as parcelas |
| Quitação (RF25) | Cancela todas as parcelas `PREVISTO` (as `REALIZADO` ficam), cria opcionalmente um lançamento `"<desc> (quitação)"` e marca o parcelamento `QUITADO`. Parcelamento não ativo → 422 `PARCELAMENTO_NAO_ATIVO` |
| Lançamento de quitação | Despesa `FIXA`, `parcelamentoId` preenchido e `numeroParcela` nulo; status `REALIZADO` se a data ≤ hoje, senão `PREVISTO` |

### Lançamentos gerados (ambas)
Seguem as regras da Fase 2: não podem ser excluídos (422 `LANCAMENTO_GERADO`), podem ser editados individualmente (marca `editado_manualmente`, RF16), efetivados e cancelados.

## 4. Persistência

- Novas entidades `Recorrencia` e `Parcelamento` (tabelas das migrações V3, **sem nova migração**). `Recorrencia.contemCompetencia` e `Recorrencia.dataEm` concentram a regra de período e de dia do mês.
- `Lancamento.recorrenciaId` e `parcelamentoId` continuam `Long` simples (sem associação JPA); `Lancamento.isGerado()` identifica lançamentos gerados.
- Novas consultas em `LancamentoRepository`: busca por recorrência + status + competência ≥ X (RF21/RF22), `findRecorrenciaIdsComLancamento` (idempotência em lote, uma query por competência) e lançamentos de um parcelamento ordenados por número da parcela.
- `RecorrenciaRepository.findUsuarioIdsComRecorrenciaAtiva` alimenta o job.

## 5. Concorrência e transações

`MaterializacaoRecorrenciaService` usa um `TransactionTemplate` com `REQUIRES_NEW`:
- consultas de leitura (`listar`) podem disparar a materialização sem se tornarem transações de escrita;
- se job e requisição materializam ao mesmo tempo, a violação da unicidade (`DataIntegrityViolationException`) desfaz só aquela transação, a operação é **repetida uma vez** (relendo o que já existe) e, se persistir, é abandonada sem propagar erro;
- ao criar/alterar a regra usa `gerarCorrenteESeguinte`, que roda **na transação corrente** (a recorrência ainda não foi comitada e não seria visível a uma transação nova).

## 6. Estrutura de código adicionada

```
controller/   RecorrenciaController, ParcelamentoController
service/      RecorrenciaService, ParcelamentoService, MaterializacaoRecorrenciaService
scheduler/    RecorrenciaScheduler
repository/   RecorrenciaRepository, ParcelamentoRepository (+ LancamentoRepository ampliado)
model/        entity/Recorrencia, entity/Parcelamento, enums/StatusParcelamento
dto/request/  RecorrenciaRequest, ParcelamentoRequest, QuitacaoRequest
dto/response/ RecorrenciaResponse, ParcelamentoResponse, ParcelamentoDetalheResponse
mapper/       RecorrenciaMapper, ParcelamentoMapper
```
`LancamentoService` ganhou a dependência de `MaterializacaoRecorrenciaService`.

## 7. Testes

| Classe | Tipo | Cobre |
|---|---|---|
| `MaterializacaoRecorrenciaServiceTest` (16) | Unitário | Dados do lançamento gerado, dia 31 em fev (comum e bissexto) / abr / mar, ignora fora do período / inativa / categoria inativa, período inclusivo, **idempotência** (e rodar 2×), `garantir` (além do limite, sem competência, competência passada), corrida com retry e desistência, job por usuário com isolamento de falha, `gerarCorrenteESeguinte` |
| `RecorrenciaServiceTest` (15) | Unitário | Criar (padrões, validações), alterar propaga só a previstos futuros não editados, nunca consulta realizados, cancela os que saem do período, desativar/reativar, troca de categoria, encerrar (idempotente), 404 |
| `ParcelamentoServiceTest` (14) | Unitário | 30/48 → 19 parcelas (numeração, descrição, datas, atributos), `parcelaInicial` omitida, parcela única, datas de fim de mês, validações, detalhe (pagas/restantes/valor pago/saldo/última), quitação com e sem valor, status futuro, parcelamento não ativo |
| `RecorrenciaSchedulerTest` (2) | Unitário | Delegação e cron `0 0 1 * * *` com fuso configurável |
| `RecorrenciaIntegrationTest` (15) | HTTP + H2 | Geração do mês atual/seguinte (e nada além), consultas repetidas sem duplicar, materialização sob demanda de meses passados com dia ajustado, período com fim, alteração (preserva realizado / editado / meses passados), fim cancela posteriores, encerrar, desativar/reativar, lançamento gerado (excluir × cancelar), validações, receita recorrente, isolamento A×B |
| `ParcelamentoIntegrationTest` (12) | HTTP + H2 | 30/48 completo (19 parcelas, atributos, datas, saldo devedor 17.100), parcelas na listagem de lançamentos, datas de fim de mês, lista e detalhe, efetivar/cancelar parcela, parcela gerada (excluir × editar), quitação com e sem valor, quitar de novo, validações, isolamento A×B |

O `AbstractApiTest` ganhou `listarLancamentos(token, query)`.

## 8. Decisões e desvios em relação ao PRD

1. **Categoria inativa pausa a recorrência:** a materialização pula recorrências cuja categoria está inativa (RN05: categoria inativa não recebe lançamentos). Ao reativar a categoria, a geração volta ao normal.
2. **Meses passados são materializados sob demanda**, ao consultar a competência (a partir da `competenciaInicio`). Eles nascem `PREVISTO` (RF19), então aparecem como vencidos até serem efetivados ou cancelados.
3. **`ativa` no `PUT`** (RF17 lista o campo `ativa`): `false` equivale ao `DELETE` (cancela os previstos futuros); `true` sobre uma regra inativa a reativa e restaura os cancelados futuros não editados. Limitação: um lançamento que o usuário cancelou individualmente (sem tê-lo editado) também é restaurado na reativação.
4. **Encerrar cancela também previstos editados manualmente** (RF22 fala em "PREVISTOS futuros", sem exceção).
5. **Quitação como despesa `FIXA`** vinculada ao parcelamento (sem `numeroParcela`): evita que o valor único entre na média de despesas **variáveis** da projeção (Fase 5) e o mantém contabilizado na categoria de dívida (indicador de endividamento).
6. **`valorPago` inclui a quitação**; `parcelasPagas` conta só parcelas numeradas.
7. **Descrição do parcelamento limitada a 100 caracteres** para caber o sufixo `" (n/N)"` na coluna de 120.
8. **`ENCERRADO` não é atribuído** no MVP (existe no enum e na constraint do banco por contrato do PRD).
9. **Detalhe aninhado:** `POST/GET` do parcelamento devolvem `{ parcelamento{...}, ...cálculos, parcelas[] }` em vez de campos soltos.
10. **Job não testado de ponta a ponta no relógio real:** o teste cobre a delegação e a expressão cron; a lógica de materialização é coberta pelos testes do serviço.

## 9. Pontos para as próximas fases

- **Fase 4 (resumos):** `ResumoService` deve chamar `MaterializacaoRecorrenciaService.garantir(usuarioId, competencia)` antes de agregar (RF19), e ignorar `CANCELADO` (RN03).
- **Fase 5 (projeção):** `ProjecaoService` é somente leitura — não deve chamar a materialização. Deve somar recorrências ativas vigentes **sem** lançamento na competência como valores virtuais (passo 2 do §5.3), respeitando a mesma regra de período e de categoria ativa de `Recorrencia.contemCompetencia`/`MaterializacaoRecorrenciaService`. Ao estimar variáveis, a quitação `FIXA` não polui a média.
- **Fase 6 (alertas):** `LANCAMENTO_VENCIDO` (despesa `PREVISTO` com data < hoje) passará a incluir lançamentos de recorrências de meses passados materializados sob demanda.
- Performance: `garantir` adiciona uma consulta de recorrências ativas e uma consulta em lote por chamada de listagem; medir contra o alvo de p95 (RNF03) quando houver volume.
