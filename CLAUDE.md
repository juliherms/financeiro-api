# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Estado do repositório

O [prd.md](prd.md) (PRD v1.0, em português) é a fonte da verdade: leia a seção relevante antes de implementar. Não é um repositório git. A implementação segue as fases da seção 12 (0 Setup → 7 Acabamento), sem avançar de fase com testes falhando.

**Progresso:** Fase 0 (setup) e Fase 1 (auth, configuração, categorias padrão) concluídas. Fase 2 (categorias e lançamentos) concluída, inclusive validação no PostgreSQL ([specs/fase-2-categorias-lancamentos.md](specs/fase-2-categorias-lancamentos.md)). Fase 3 (recorrências e parcelamentos) concluída, com 145 testes verdes e validação no PostgreSQL ([specs/fase-3-recorrencias-parcelamentos.md](specs/fase-3-recorrencias-parcelamentos.md)). Fase 4 (resumos e saldos) concluída ([specs/fase-4-resumos-saldos.md](specs/fase-4-resumos-saldos.md)). Fase 5 (projeções e cenários) concluída, com o exemplo do §5.3 reproduzido em teste ([specs/fase-5-projecoes.md](specs/fase-5-projecoes.md)). Fase 6 (orçamento, metas, alertas, saúde financeira) concluída, com 276 testes verdes ([specs/fase-6-orcamento-metas-alertas-saude.md](specs/fase-6-orcamento-metas-alertas-saude.md)); `./mvnw verify` com Docker ativo passou (276 testes, 0 pulados), validando as queries das Fases 4–6 no PostgreSQL. Fase 7 (acabamento) concluída, com 290 testes verdes e 0 pulados (Docker ativo), regra JaCoCo ≥ 80% em `service` no build, `docker compose up` validado e auditoria RF/RN × testes ([specs/fase-7-acabamento.md](specs/fase-7-acabamento.md)). Projeto completo pelo plano do PRD §12.

## Documentação por fase (`specs/`)

Ao concluir cada fase, crie `specs/fase-N-<tema>.md` (ex.: [specs/fase-1-auth.md](specs/fase-1-auth.md)) no mesmo formato: escopo e endpoints, regras, modelo/persistência, estrutura de código, testes, decisões e desvios em relação ao PRD, e pontos para as próximas fases. Leia as specs das fases anteriores antes de começar uma nova.

## Projeto

API REST multiusuário de finanças pessoais (receitas, despesas, recorrências, parcelamentos, saldo mês a mês, projeções com cenários, orçamento, metas, alertas, saúde financeira). Java 21, Spring Boot 3.5.x, Maven, base path `/api/v1`, pacote raiz `br.com.financas`.

## Comandos (PRD §10; validados nas Fases 0 e 1)

```bash
./mvnw spring-boot:run     # perfil dev, H2 em memória (MODE=PostgreSQL)
docker compose up --build  # app + PostgreSQL 16
./mvnw verify              # testes + JaCoCo (meta ≥ 80% em service)
./mvnw test -Dtest=NomeDaClasseTest#metodo   # um único teste
```

Variáveis de ambiente: `JWT_SECRET` (mín. 32 bytes), `JWT_EXPIRATION_MINUTES`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `APP_TIMEZONE`, `CORS_ALLOWED_ORIGINS`. Perfis: `dev` (padrão), `docker`/`prod`, `test`.

## Arquitetura

MVC em camadas: `controller` → `service` → `repository` (+ `model/entity`, `dto/request|response` como records, `mapper` MapStruct, `scheduler`, `security`, `exception`, `config`). Estrutura completa em PRD §7.2.

Regras de camada que atravessam o código:
- Controllers sem regra de negócio; nunca expõem entidade. Services são `@Transactional` e recebem `Long usuarioId` como **primeiro parâmetro**; o usuário vem sempre do JWT (`@AuthenticationPrincipal Jwt`), nunca do corpo/rota.
- Todas as queries de repository filtram por `usuario_id`. Recurso de outro usuário → **404** (não 403).
- `SaldoService` e `ProjecaoService` são somente leitura. Somas por competência/categoria são feitas no banco (JPQL/projections), não em memória.
- Use `java.time.Clock` injetado, nunca `LocalDate.now()`.
- Lombok só em entidades (`@Getter @Setter @NoArgsConstructor`); DTOs são records. JWT via `oauth2-resource-server` + `NimbusJwtEncoder` HS256, sem libs de terceiros.
- Nomes de domínio em português; erros em RFC 9457 `ProblemDetail` (400 validação, 404, 409 duplicidade, 422 regra de negócio, com campo `codigo`).

## Regras de domínio não óbvias

- Valores em `BigDecimal` escala 2, `HALF_EVEN`; sempre positivos no cadastro (sinal vem do tipo). Lançamentos `CANCELADO` são ignorados em todos os cálculos.
- Competência é `YearMonth`, persistida como `CHAR(7)` `YYYY-MM` via `AttributeConverter`. Tipo do lançamento é herdado da categoria (e desnormalizado na tabela).
- Status padrão: data ≤ hoje → `REALIZADO`, senão `PREVISTO`. Categoria inativa não recebe lançamentos/recorrências/parcelamentos; categorias com lançamentos só são desativadas.
- Categorias padrão e configuração financeira são criadas no cadastro via `CategoriaService.criarPadroes` / `enum CategoriaPadrao` — **não** em migração Flyway.
- Recorrências: materialização idempotente (unique `recorrencia_id + competencia`) pelo job diário 01:00 **e** sob demanda ao consultar competência ≤ mês atual+1; dia inexistente → último dia do mês; alterar regra só afeta PREVISTOS futuros com `editado_manualmente = false`; encerrar cancela PREVISTOS futuros.
- Parcelamento gera todos os lançamentos restantes (`"<desc> (n/N)"`, natureza FIXA); `parcelaInicial=30` de 48 gera 19. Quitação cancela as PREVISTAS.
- Projeção (PRD §5.3): lançamentos reais + recorrências virtuais ainda não materializadas + médias de variáveis (K meses fechados); cenários só ajustam os valores **estimados**; PESSIMISTA zera receitas variáveis estimadas. O exemplo numérico do §5.3 deve virar teste.
- Limites de saúde financeira ficam em properties (`financas.saude`), não hardcoded.

## Banco e migrações

Flyway V1–V5 (SQL compatível com PostgreSQL e H2 `MODE=PostgreSQL`), `ddl-auto=validate`. Testes: Service com Mockito + `Clock.fixed`; repository/integração com Testcontainers (PostgreSQL). Cenários obrigatórios em PRD §11.

## Convenções

Conventional Commits, commits pequenos por fase. Sem `System.out` (SLF4J); nunca logar senha/token. Nenhum segredo versionado.
