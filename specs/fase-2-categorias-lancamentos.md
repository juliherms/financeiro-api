# Fase 2 — Categorias e lançamentos

**Status:** concluída — verde em H2 e validada contra PostgreSQL 16 (ver §8).
**PRD:** US02, US03, US13, US14, RF06–RF16, RN01–RN05
**Testes novos:** 52 (8 + 21 unitários de service, 7 + 16 de integração HTTP). Suíte total: 70 testes, 0 falhas, 0 ignorados (com Docker ativo).

## 1. Escopo entregue

| Item | Descrição |
|---|---|
| CRUD de categorias | Listar com filtros, criar, atualizar, ativar e desativar (RF06–RF08, US13) |
| CRUD de lançamentos | Criar, obter, atualizar, listar paginado com filtros, efetivar, cancelar, excluir (RF09–RF16, US02, US03, US14) |

Fora desta fase: recorrências e parcelamentos (Fase 3). As colunas `recorrencia_id`, `parcelamento_id` e `numero_parcela` já existem na entidade, mas só serão preenchidas pela Fase 3.

## 2. Endpoints (prefixo `/api/v1`, todos autenticados)

### Categorias
| Método | Rota | Resultado |
|---|---|---|
| GET | `/categorias?tipo=&ativa=` | 200, lista ordenada por tipo e nome |
| POST | `/categorias` | 201. Corpo: `nome`, `tipo`, `naturezaPadrao`, `divida?` (padrão `false`) |
| PUT | `/categorias/{id}` | 200. Corpo: `nome`, `naturezaPadrao`, `divida` (o **tipo é imutável**) |
| PATCH | `/categorias/{id}/desativar` · `/ativar` | 204, idempotentes |

- Nome duplicado para o mesmo usuário e tipo, ignorando maiúsculas/minúsculas e espaços nas pontas → **409** `CATEGORIA_DUPLICADA`. O mesmo nome em outro tipo, ou em outro usuário, é permitido.
- Não há `DELETE`: categorias só são desativadas (RF07). Isso dispensa a checagem "tem lançamentos".
- Categoria de outro usuário ou inexistente → **404**.

### Lançamentos
| Método | Rota | Resultado |
|---|---|---|
| GET | `/lancamentos?competencia=&tipo=&natureza=&categoriaId=&status=&page=&size=` | 200, página |
| GET | `/lancamentos/{id}` | 200 |
| POST | `/lancamentos` | 201 |
| PUT | `/lancamentos/{id}` | 200 |
| PATCH | `/lancamentos/{id}/efetivar` | 200. Corpo opcional `{valor?, data?}` |
| PATCH | `/lancamentos/{id}/cancelar` | 204, idempotente |
| DELETE | `/lancamentos/{id}` | 204 |

**Corpo de criação/atualização:** `descricao` (obrigatória, máx. 120), `valor` (> 0, até 13 inteiros e 2 decimais), `data`, `categoriaId`, e opcionais `natureza`, `status`, `observacao` (máx. 500). Um `tipo` enviado pelo cliente é ignorado.

**Listagem:** `page` padrão 0, `size` padrão 20 (1–100). Ordenação fixa por `data` desc, depois `id` desc. Resposta:
`{ conteudo[], pagina, tamanho, totalElementos, totalPaginas }`. Parâmetros inválidos (ex.: `competencia=2026-13`, `size=101`) → 400. Lançamentos `CANCELADO` aparecem na listagem (filtre por `status` para isolá-los).

## 3. Regras de negócio

| Regra | Onde |
|---|---|
| Tipo herdado da categoria e gravado no lançamento (RF10) | `LancamentoService.criar/atualizar` |
| Natureza omitida → natureza padrão da categoria (RF11) | `criar` |
| Status omitido: data ≤ hoje → `REALIZADO`, data > hoje → `PREVISTO` (RF12), usando o `Clock` | `statusPadrao` |
| Competência sempre derivada da data (RF13) | `Lancamento.definirData` |
| Categoria inativa não recebe lançamentos → 422 `CATEGORIA_INATIVA` (RN05) | `exigirCategoriaAtiva` |
| Valor normalizado para escala 2, `HALF_EVEN` (RN02) | `Dinheiro.normalizar` |
| Lançamento de outro usuário ou categoria de outro usuário → 404 (RN04) | `findByIdAndUsuarioId` |
| Gerado (recorrência/parcelamento) editado via PUT fica `editado_manualmente = true` (RF16) | `atualizar` |

**Efetivar (RF15):** só `PREVISTO` → `REALIZADO`; outro status → 422 `STATUS_INVALIDO`. Valor/data informados substituem os atuais (a competência é recalculada). Em lançamento gerado, só marca `editado_manualmente` se o ajuste realmente mudar valor ou data.

**Cancelar:** qualquer status vira `CANCELADO` (idempotente). Lançamentos cancelados são ignorados nos cálculos (RN03) — isso será aplicado a partir da Fase 4.

**Excluir:** só lançamentos avulsos. Gerado → 422 `LANCAMENTO_GERADO` (devem ser cancelados).

## 4. Persistência

- Nova entidade `Lancamento` (tabela da migração V4, **sem nova migração**). Relações `usuario` e `categoria` são `LAZY`. `recorrenciaId` e `parcelamentoId` são `Long` simples por enquanto, porque as entidades de recorrência/parcelamento ainda não existem; a Fase 3 pode trocá-los por associações.
- `LancamentoRepository` estende `JpaSpecificationExecutor`; o `findAll(spec, pageable)` é sobrescrito com `@EntityGraph("categoria")` para evitar N+1 ao montar `categoriaNome`.
- `LancamentoSpecs.doUsuario(usuarioId, filtro)` monta a consulta dinâmica e **sempre** inclui o filtro por usuário.
- `CategoriaRepository` ganhou `findByIdAndUsuarioId` e `existsBy...NomeNormalizado[AndIdNot]`.

## 5. Estrutura de código adicionada

```
controller/   CategoriaController, LancamentoController
service/      CategoriaService (CRUD + criarPadroes), LancamentoService
repository/   LancamentoRepository, LancamentoSpecs (+ CategoriaRepository ampliado)
model/        entity/Lancamento, enums/StatusLancamento
dto/request/  LancamentoRequest, LancamentoFiltro, EfetivarRequest,
              CategoriaCriarRequest, CategoriaAtualizarRequest
dto/response/ LancamentoResponse, CategoriaResponse, PaginaResponse<T>
mapper/       LancamentoMapper, CategoriaMapper (MapStruct)
```

`CategoriaService.buscar(usuarioId, id)` é público e deve ser usado pelos próximos services (recorrência, parcelamento, orçamento) para resolver categorias com o isolamento por usuário.

## 6. Testes

| Classe | Tipo | Cobre |
|---|---|---|
| `CategoriaServiceTest` (8) | Unitário | 20 padrões sem duplicidade, normalização de nome, duplicidade na criação e atualização (ignorando a própria categoria), ativar/desativar idempotente, 404 |
| `LancamentoServiceTest` (21) | Unitário (`Clock.fixed` em 2026-12-06) | Tipo/natureza herdados, os 3 casos de status padrão (ontem, hoje, amanhã), status informado, `CANCELADO` na criação, categoria inativa/inexistente, atualização (competência, troca de categoria, `editado_manualmente`, cancelado), efetivar (sem ajuste, com ajuste, ajuste igual, avulso, status inválido), cancelar, excluir avulso x gerado, paginação |
| `CategoriaIntegrationTest` (7) | HTTP + H2 | Filtros, duplicidade, validação, atualização, ativar/desativar, isolamento entre usuários |
| `LancamentoIntegrationTest` (16) | HTTP + H2 | Criação (defaults, tipo ignorado, validações, categoria inativa/alheia), obter/atualizar, efetivar, cancelar, excluir, isolamento A×B em todas as operações, filtros combinados, ordenação, paginação, parâmetros inválidos |

`AbstractApiTest` ganhou os helpers `categoriaId(token, nome)` e `criarLancamento(token, corpo)`.

## 7. Decisões e desvios em relação ao PRD

1. **Tipo da categoria imutável** no `PUT` (o PRD lista `tipo` entre os campos do CRUD). O tipo fica desnormalizado nos lançamentos; mudá-lo exigiria reescrevê-los.
2. **Sem `DELETE /categorias`**, em linha com o contrato da §8 do PRD e com o RF07.
3. **`PUT /lancamentos`:** `natureza` e `status` omitidos **mantêm o valor atual** (na criação assumem os padrões do PRD). `status = CANCELADO` não é aceito no corpo (422); use a ação de cancelar.
4. **Lançamento cancelado não pode ser editado nem efetivado** (422 `LANCAMENTO_CANCELADO` / `STATUS_INVALIDO`).
5. **Troca de categoria no PUT** só exige categoria ativa se a categoria mudou; editar um lançamento que já usa uma categoria hoje inativa é permitido.
6. **Paginação com envelope próprio** em português (`PaginaResponse`), em vez da serialização padrão de `Page`.
7. **Materialização de recorrências sob demanda (RF19)** ao listar uma competência fica para a Fase 3, quando houver recorrências.

## 8. Verificação no PostgreSQL

Na primeira execução o `PostgresSchemaValidationTest` (Testcontainers) foi ignorado por falta de Docker. Reexecutado com o Docker ativo, **passou contra PostgreSQL 16 real** (1 teste, 0 falhas, 0 ignorados): migrações V1–V5 aplicadas e `ddl-auto=validate` aceitou o mapeamento da entidade `Lancamento`, incluindo `competencia` (`CHAR(7)` com `@JdbcTypeCode(CHAR)`) e `numero_parcela` (`SMALLINT`). Comando: `./mvnw test -Dtest=PostgresSchemaValidationTest`.

## 9. Pontos para as próximas fases

- Fase 3: gerar lançamentos preenchendo `recorrenciaId`, `parcelamentoId`, `numeroParcela` e `editadoManualmente`; reaproveitar `CategoriaService.buscar` e a regra RN05.
- Fases 4–6: toda soma deve ignorar `CANCELADO` (RN03) e filtrar por `usuario_id`; usar agregações JPQL com projections, não carregar listas em memória.
- Ao listar/resumir competências ≤ mês atual + 1, chamar a materialização sob demanda (RF19), isolada do código de leitura.
