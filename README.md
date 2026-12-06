# Finanças Pessoais API

API REST multiusuário de finanças pessoais: receitas, despesas, recorrências, parcelamentos, saldo mês a mês, projeções com cenários, orçamento, metas, alertas e saúde financeira.

Java 21 · Spring Boot 3.5 · Maven · PostgreSQL 16 (H2 em dev) · Flyway · JWT (HS256). Base path: `/api/v1`. Requisitos completos em [prd.md](prd.md); documentação por fase em [specs/](specs/).

## Como rodar

### Desenvolvimento (H2 em memória)

```bash
./mvnw spring-boot:run
```

Sobe no perfil `dev` em http://localhost:8080 com H2 (`MODE=PostgreSQL`) e um segredo JWT de desenvolvimento.

### Docker (app + PostgreSQL)

```bash
cp .env.example .env     # preencha DB_PASSWORD e JWT_SECRET (mínimo 32 bytes)
docker compose up --build
```

### Variáveis de ambiente

| Variável | Descrição | Padrão |
|---|---|---|
| `JWT_SECRET` | Segredo HS256, mín. 32 bytes (obrigatório fora do `dev`) | — |
| `JWT_EXPIRATION_MINUTES` | Validade do token | `60` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexão com o PostgreSQL | — |
| `APP_TIMEZONE` | Fuso para "hoje" e para o job de recorrências | `America/Sao_Paulo` |
| `CORS_ALLOWED_ORIGINS` | Origens permitidas | `http://localhost:3000` |

Perfis: `dev` (padrão), `docker`/`prod`, `test`. Nenhum segredo é versionado: `.env` está no `.gitignore`.

## Documentação interativa

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Coleção de requisições: [requests.http](requests.http) (IntelliJ HTTP Client ou extensão REST Client do VS Code)

## Exemplos rápidos (curl)

```bash
# 1. Cadastro (cria também a configuração e as categorias padrão)
curl -X POST http://localhost:8080/api/v1/auth/registrar \
  -H 'Content-Type: application/json' \
  -d '{"nome":"Ana Souza","email":"ana@exemplo.com","senha":"senha1234"}'

# 2. Login
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"ana@exemplo.com","senha":"senha1234"}' | jq -r .accessToken)

# 3. Categorias (para obter o categoriaId)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/categorias?tipo=DESPESA

# 4. Lançamento
curl -X POST http://localhost:8080/api/v1/lancamentos \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"descricao":"Conta de luz","valor":245.90,"data":"2026-12-10","categoriaId":4}'

# 5. Resumo do mês, projeção e saúde financeira
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/resumos/2026-12
curl -H "Authorization: Bearer $TOKEN" "http://localhost:8080/api/v1/projecoes?meses=6"
curl -H "Authorization: Bearer $TOKEN" "http://localhost:8080/api/v1/saude-financeira?competencia=2026-12"
```

## Endpoints

Todas as rotas exigem `Authorization: Bearer <jwt>`, exceto `/auth/**`, `/actuator/health` e o Swagger.

| Recurso | Rotas |
|---|---|
| Auth / usuário | `POST /auth/registrar`, `POST /auth/login`, `GET /me` |
| Configuração | `GET/PUT /configuracao` |
| Categorias | `GET/POST /categorias`, `PUT /categorias/{id}`, `PATCH /categorias/{id}/ativar\|desativar` |
| Lançamentos | `GET/POST /lancamentos`, `GET/PUT/DELETE /lancamentos/{id}`, `PATCH .../efetivar`, `PATCH .../cancelar` |
| Recorrências | `GET/POST /recorrencias`, `GET/PUT/DELETE /recorrencias/{id}` |
| Parcelamentos | `GET/POST /parcelamentos`, `GET /parcelamentos/{id}`, `POST .../quitar` |
| Resumos | `GET /resumos/{competencia}`, `GET /resumos?de=&ate=` |
| Projeções | `GET /projecoes?meses=` |
| Orçamentos | `GET/POST /orcamentos`, `PUT/DELETE /orcamentos/{id}` |
| Metas | `GET/POST /metas`, `PUT/DELETE /metas/{id}` |
| Alertas e saúde | `GET /alertas`, `GET /saude-financeira?competencia=` |

Erros seguem RFC 9457 (`ProblemDetail`) com campo `codigo`: 400 validação, 404 não encontrado (inclusive recurso de outro usuário), 409 duplicidade, 422 regra de negócio.

## Testes e cobertura

```bash
./mvnw verify                                  # testes + JaCoCo
./mvnw test -Dtest=NomeDaClasseTest#metodo     # um único teste
```

- Testes de service com Mockito e `Clock.fixed`; integração com MockMvc (H2).
- Testes com Testcontainers rodam no PostgreSQL 16 e exigem Docker (são ignorados sem ele).
- `verify` **falha** se a cobertura de linhas do pacote `service` ficar abaixo de 80%. Relatório em `target/site/jacoco/index.html`.
- Isolamento entre usuários e jornada completa: `IsolamentoUsuariosIntegrationTest`, `JornadaCompletaIntegrationTest`.

## Estrutura

`controller → service → repository` (+ `model/entity`, `dto/request|response`, `mapper`, `scheduler`, `security`, `exception`, `config`) sob `br.com.financas`. Migrações Flyway V1–V5 em `src/main/resources/db/migration`.
