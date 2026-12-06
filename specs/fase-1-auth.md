# Fase 1 — Autenticação, configuração e categorias padrão

**Status:** concluída · **PRD:** US01, RF01–RF05, RF32 (parcial: leitura/atualização), RNF04, RNF05, RNF09, §9
**Testes:** 18 passando (`./mvnw verify`), incluindo validação contra PostgreSQL 16 via Testcontainers.

## 1. Escopo entregue

| Item | Descrição |
|---|---|
| Registro | `POST /api/v1/auth/registrar` cria usuário, configuração financeira padrão e as 20 categorias padrão (RF01, RF03, RF04) |
| Login | `POST /api/v1/auth/login` devolve JWT HS256 (RF02) |
| Usuário logado | `GET /api/v1/me` (RF05) |
| Configuração | `GET` e `PUT /api/v1/configuracao` (RF32) |
| Segurança | Resource server JWT stateless, CSRF desabilitado, CORS por propriedade, 401 em ProblemDetail |

Fora desta fase (Fase 2): CRUD de categorias (listar, criar, editar, ativar/desativar). Hoje só existe a criação dos padrões.

## 2. Endpoints

Todas as rotas têm o prefixo `/api/v1` (aplicado por `WebConfig` apenas aos controllers de `br.com.financas.controller`).

### `POST /auth/registrar` — público → 201
```json
{ "nome": "Ana", "email": "ana@exemplo.com", "senha": "senha1234" }
```
Resposta: `{ "id", "nome", "email", "criadoEm" }`. Nunca retorna senha nem hash.

| Regra | Resultado |
|---|---|
| `nome` obrigatório, máx. 120 | 400 |
| `email` obrigatório, formato válido, máx. 160 | 400 |
| `senha` de 8 a 72 caracteres, com ao menos 1 letra e 1 número | 400 |
| E-mail já cadastrado (ignora maiúsculas/minúsculas) | 409, `codigo = EMAIL_JA_CADASTRADO` |

### `POST /auth/login` — público → 200
```json
{ "email": "ana@exemplo.com", "senha": "senha1234" }
```
Resposta: `{ "accessToken": "...", "tokenType": "Bearer", "expiresIn": 3600 }` (`expiresIn` em segundos).
Qualquer falha (e-mail inexistente ou senha errada) retorna **401** com `codigo = CREDENCIAIS_INVALIDAS` e a mesma mensagem "Credenciais inválidas".

### `GET /me` — autenticado → 200
Retorna `{ id, nome, email, criadoEm }` do usuário do token.

### `GET /configuracao` e `PUT /configuracao` — autenticado → 200
O `PUT` é substituição completa: todos os campos são obrigatórios.

| Campo | Padrão no cadastro | Faixa validada |
|---|---|---|
| `saldoInicial` | 0,00 | qualquer valor, até 13 inteiros e 2 decimais |
| `competenciaSaldoInicial` | mês do cadastro (`YYYY-MM`) | — |
| `mesesMediaVariaveis` | 3 | 1–12 |
| `horizonteProjecaoMeses` | 12 | 1–24 |
| `incluirReceitasVariaveisNaProjecao` | `false` | — |
| `ajusteOtimistaPercentual` | 10 | 0–50 |
| `ajustePessimistaPercentual` | 15 | 0–100 |
| `percentualAlertaOrcamento` | 80 | 50–100 |

Violação de faixa → 400 com `errors[{campo, mensagem}]`.

## 3. Autenticação e segurança

- **Token:** HS256 via `NimbusJwtEncoder`/`NimbusJwtDecoder` (sem biblioteca JWT de terceiros). Claims: `sub` = id do usuário, `email`, `iat`, `exp`. Validade em `financas.jwt.expiration-minutes` (env `JWT_EXPIRATION_MINUTES`, padrão 60).
- **Segredo:** `JWT_SECRET`, mínimo 32 bytes. `JwtConfig` lança `IllegalStateException` no boot se estiver ausente ou curto. Só o perfil `dev` tem um valor padrão (`application-dev.yml`); nos demais perfis a variável é obrigatória.
- **Usuário logado:** sempre obtido do token com `@AuthenticationPrincipal Jwt` e `UsuarioAutenticado.id(jwt)`. Nenhum endpoint aceita `usuarioId` do corpo ou da rota.
- **Senhas:** BCrypt (`BCryptPasswordEncoder`).
- **Enumeração de usuários:** quando o e-mail não existe, o login ainda compara a senha com um hash fictício (`AuthService.hashFicticio`), igualando o custo de tempo.
- **401 padronizado:** `ProblemDetailAuthenticationEntryPoint` responde em `application/problem+json` (`codigo = NAO_AUTENTICADO`) para token ausente, inválido ou adulterado.
- **CORS:** origens em `financas.cors.allowed-origins` (env `CORS_ALLOWED_ORIGINS`, lista separada por vírgula).
- **Rotas públicas:** `/api/v1/auth/**`, `/actuator/health`, Swagger (`/swagger-ui.html`, `/v3/api-docs/**`) e `/h2-console/**` (apenas útil no perfil `dev`). Todo o resto exige token.
- **Logs:** nenhum log de corpo de requisição de autenticação, senha ou token.

## 4. Modelo de dados e persistência

Tabelas das migrações V1 e V2 (já criadas na Fase 0): `usuario`, `configuracao_financeira`, `categoria`.

| Entidade | Pontos de atenção |
|---|---|
| `Usuario` | `email` é gravado sempre em minúsculas (`AuthService` normaliza com `trim` + `toLowerCase(Locale.ROOT)`); a unicidade é uma constraint simples sobre a coluna. `criadoEm` usa `LocalDateTime` calculado a partir do `Clock`. |
| `ConfiguracaoFinanceira` | Relação 1:1 com usuário. Percentuais e saldo normalizados para escala 2 / `HALF_EVEN` (`Dinheiro.normalizar`). Campos `SMALLINT` mapeados como `Integer` com `@JdbcTypeCode(SqlTypes.SMALLINT)`. |
| `Categoria` | Coluna extra `nome_normalizado` (= `lower(trim(nome))`), mantida por `setNome()`, usada na unique `(usuario_id, tipo, nome_normalizado)` (RF08). |
| `CompetenciaConverter` | `AttributeConverter<YearMonth,String>` com `autoApply`; persiste `YYYY-MM` em `CHAR(7)`. O campo usa `@JdbcTypeCode(SqlTypes.CHAR)` para passar no `ddl-auto=validate` (PostgreSQL reporta `bpchar`). |

**Categorias padrão:** definidas no `enum CategoriaPadrao` (20 itens, PRD §4.2) e criadas por `CategoriaService.criarPadroes(usuario)` no cadastro. Não ficam em migração Flyway.

## 5. Estrutura de código adicionada

```
config/        (já existente) Dinheiro, ClockConfig
security/      JwtProperties, JwtConfig, JwtService, UsuarioAutenticado,
               ProblemDetailAuthenticationEntryPoint, SecurityConfig (atualizada)
controller/    AuthController, UsuarioController (/me), ConfiguracaoController
service/       AuthService, UsuarioService, ConfiguracaoService, CategoriaService
repository/    UsuarioRepository, ConfiguracaoFinanceiraRepository, CategoriaRepository
model/entity/  Usuario, ConfiguracaoFinanceira, Categoria, CategoriaPadrao, CompetenciaConverter
model/enums/   TipoLancamento, Natureza
dto/request/   RegistrarRequest, LoginRequest, ConfiguracaoRequest
dto/response/  UsuarioResponse, TokenResponse, ConfiguracaoResponse
mapper/        UsuarioMapper, ConfiguracaoMapper (MapStruct)
exception/     CredenciaisInvalidasException (+ handler 401 em GlobalExceptionHandler)
```

Convenções mantidas: controllers sem regra de negócio, DTOs como records, Lombok só em entidades, services `@Transactional`, `Clock` injetado.

## 6. Testes

| Classe | Tipo | Cobre |
|---|---|---|
| `AuthServiceTest` | Unitário (Mockito + `Clock.fixed`) | Normalização de e-mail, hash da senha, criação de configuração e categorias, e-mail duplicado sem efeitos colaterais, login válido, senha errada, e-mail inexistente (hash fictício) |
| `AuthIntegrationTest` | MockMvc + `@SpringBootTest` (H2) | Registro 201 sem expor senha, 409 com caixa diferente, 400 de senha fraca e campos inválidos, claims do JWT, 401 genérico igual para os dois casos de falha, `/me` com token ausente/adulterado/lixo, 20 categorias padrão corretas, configuração padrão, atualização com validação das 5 faixas, isolamento de configuração entre usuários |
| `PostgresSchemaValidationTest` | Testcontainers (PostgreSQL 16) | Migrações V1–V5 e `ddl-auto=validate` no banco real. Ignorado automaticamente se não houver Docker |
| `FinancasApplicationTests` | Fumaça (Fase 0) | `/actuator/health` público e 401 sem token |

Executar: `./mvnw verify` (todos) ou `./mvnw test -Dtest=AuthIntegrationTest`.
Helpers para fases seguintes: `AbstractApiTest` (em `src/test/.../integration`) oferece `registrar`, `login` e `novoUsuarioComToken()`.

## 7. Decisões e desvios em relação ao PRD

1. **`nome_normalizado` e `email` em minúsculas** substituem os índices únicos sobre `lower(...)` do PRD, porque o H2 não suporta índice funcional. O comportamento (unicidade case-insensitive) é o mesmo.
2. **Senha limitada a 72 caracteres:** o BCrypt ignora o que passa de 72 bytes. O PRD só define o mínimo.
3. **`PUT /configuracao` exige todos os campos**, sem atualização parcial.
4. **Segredo JWT padrão apenas no perfil `dev`**, para facilitar o desenvolvimento local; produção/docker exigem `JWT_SECRET`.
5. **401 de login** usa `CredenciaisInvalidasException` (status 401), e não o 422 do mapa de erros, porque o PRD §9 pede mensagem genérica de credencial inválida.

## 8. Pontos para as próximas fases

- A Fase 2 deve reaproveitar `UsuarioAutenticado.id(jwt)` nos controllers e `AbstractApiTest` nos testes.
- `CategoriaRepository.findByUsuarioId` é o único método por enquanto; as consultas novas devem sempre filtrar por `usuario_id` (RN04).
- `Categoria.setNome()` deve continuar sendo o único caminho para alterar o nome, para manter `nome_normalizado` consistente.
