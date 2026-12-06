# PRD — Finanças Pessoais API (Controle de Receitas, Despesas e Projeções)

> **Público deste documento:** Claude Code (agente de implementação) e o time de produto/engenharia.
> **Status:** Aprovado para MVP · **Versão:** 1.0 · **Data:** 2026-12-06

---

## 1. Visão geral

### 1.1 Problema
Muitas pessoas não sabem com clareza quanto ganham, quanto gastam e para onde vai o dinheiro a cada mês. Sem essa visão, não conseguem antecipar meses de aperto, avaliar se as dívidas cabem na renda ou se planejar para uma reserva de emergência.

### 1.2 Solução
Uma **API REST** multiusuário, construída em **Spring Boot no padrão MVC** (Controller → Service → Repository), que permite:

1. Registrar **despesas** por **segmento** (aluguel, empréstimo, financiamento, energia, academia, assinatura etc.), classificadas como **custo fixo** ou **variável**;
2. Registrar **receitas** (salário, bonificação, ganhos extras etc.);
3. Cadastrar **recorrências** (contas que se repetem todo mês) e **parcelamentos** (empréstimos e financiamentos);
4. Calcular o **saldo mês a mês** (mensal e acumulado);
5. Gerar **projeções** futuras com **cenários** (base, otimista, pessimista) e **alertas**;
6. Controlar **orçamento por categoria**, **metas financeiras** e **indicadores de saúde financeira**.

### 1.3 Objetivos do produto
| Objetivo | Métrica de sucesso |
|---|---|
| Dar visibilidade do fluxo mensal | Usuário consegue ver resumo de qualquer mês em 1 chamada |
| Antecipar problemas | Alerta de saldo negativo projetado com até 24 meses de antecedência |
| Apoiar a saúde financeira | Indicadores calculados automaticamente (taxa de poupança, comprometimento de renda, reserva de emergência) |

### 1.4 Fora de escopo (MVP)
- Interface web/mobile (somente API; o front será um projeto separado);
- Integração bancária / Open Finance / importação de extratos (OFX/CSV);
- Cartão de crédito com fatura e fechamento;
- Multimoeda (somente BRL);
- Contas compartilhadas entre usuários;
- Investimentos e rentabilidade;
- Refresh token e recuperação de senha por e-mail.

---

## 2. Personas e histórias de usuário

**Persona principal:** pessoa física, assalariada ou autônoma, que quer organizar as finanças mensais e planejar os próximos meses.

| ID | História | Prioridade |
|---|---|---|
| US01 | Como usuário, quero me cadastrar e fazer login para que meus dados fiquem protegidos | Alta |
| US02 | Quero cadastrar uma despesa informando segmento, valor, data e se é fixa ou variável | Alta |
| US03 | Quero cadastrar receitas (salário, bônus, ganhos extras) | Alta |
| US04 | Quero cadastrar contas recorrentes (aluguel, academia, assinaturas) uma única vez e vê-las em todos os meses | Alta |
| US05 | Quero cadastrar um empréstimo/financiamento em N parcelas e ver as parcelas nos meses futuros | Alta |
| US06 | Quero ver o resumo de um mês: receitas, despesas fixas, variáveis, saldo do mês e saldo acumulado | Alta |
| US07 | Quero ver a evolução mês a mês do saldo em um intervalo de meses | Alta |
| US08 | Quero ver a projeção dos próximos meses em cenários base, otimista e pessimista | Alta |
| US09 | Quero ser alertado se algum mês futuro tiver saldo negativo | Alta |
| US10 | Quero definir um limite de gasto por categoria e ser alertado ao se aproximar dele | Média |
| US11 | Quero definir metas (ex.: poupar 20% da renda, juntar R$ 10.000) e acompanhar o progresso e a data prevista para atingir | Média |
| US12 | Quero ver indicadores da minha saúde financeira com uma classificação geral | Média |
| US13 | Quero criar, renomear e desativar minhas próprias categorias | Média |
| US14 | Quero marcar um lançamento previsto como realizado (pago/recebido) | Alta |

---

## 3. Glossário e conceitos de negócio

| Termo | Definição |
|---|---|
| **Lançamento** | Registro de uma receita ou despesa com valor, data e categoria |
| **Tipo** | `RECEITA` ou `DESPESA` |
| **Natureza** | `FIXA` (valor e periodicidade previsíveis: aluguel, salário, parcela) ou `VARIAVEL` (oscila: mercado, lazer, bônus) |
| **Categoria (segmento)** | Agrupador do lançamento (Aluguel, Energia, Salário...). Cada categoria tem um tipo e uma natureza padrão |
| **Competência** | Mês/ano (`YYYY-MM`) a que o lançamento pertence; derivada da data do lançamento |
| **Status** | `PREVISTO` (ainda não pago/recebido), `REALIZADO` (efetivado) ou `CANCELADO` |
| **Recorrência** | Regra que gera um lançamento por mês automaticamente (ex.: academia R$ 120 todo dia 10) |
| **Parcelamento** | Dívida em N parcelas mensais (empréstimo, financiamento) que gera N lançamentos de despesa fixa |
| **Saldo do mês** | Receitas − Despesas da competência |
| **Saldo acumulado** | Saldo inicial do usuário + soma dos saldos mensais até a competência |
| **Projeção** | Estimativa de receitas, despesas e saldos de meses futuros |
| **Categoria de dívida** | Categoria marcada com `divida = true` (Empréstimo, Financiamento), usada no indicador de endividamento |

---

## 4. Requisitos funcionais

### 4.1 Autenticação e usuário
- **RF01** — Cadastro de usuário com nome, e-mail (único) e senha (mín. 8 caracteres, com letra e número).
- **RF02** — Login com e-mail e senha retornando um **JWT** (expiração de 60 min, configurável).
- **RF03** — No cadastro, o sistema **copia as categorias padrão** (seção 4.2) para o usuário.
- **RF04** — No cadastro, o sistema cria a **configuração financeira** padrão do usuário (seção 4.8).
- **RF05** — Endpoint `GET /me` retorna os dados do usuário autenticado.

### 4.2 Categorias (segmentos)
- **RF06** — CRUD de categorias do usuário: nome, tipo, natureza padrão, flag `divida`, flag `ativa`.
- **RF07** — Não é permitido excluir fisicamente uma categoria com lançamentos; apenas **desativar** (`ativa = false`).
- **RF08** — Nome da categoria é único por usuário e tipo (case-insensitive).

**Categorias padrão criadas no cadastro:**

| Nome | Tipo | Natureza padrão | Dívida |
|---|---|---|---|
| Aluguel | DESPESA | FIXA | não |
| Empréstimo | DESPESA | FIXA | **sim** |
| Financiamento | DESPESA | FIXA | **sim** |
| Energia | DESPESA | FIXA | não |
| Água | DESPESA | FIXA | não |
| Internet/Telefone | DESPESA | FIXA | não |
| Academia | DESPESA | FIXA | não |
| Assinatura | DESPESA | FIXA | não |
| Educação | DESPESA | FIXA | não |
| Alimentação | DESPESA | VARIAVEL | não |
| Transporte | DESPESA | VARIAVEL | não |
| Saúde | DESPESA | VARIAVEL | não |
| Lazer | DESPESA | VARIAVEL | não |
| Compras | DESPESA | VARIAVEL | não |
| Outras despesas | DESPESA | VARIAVEL | não |
| Salário | RECEITA | FIXA | não |
| Bonificação | RECEITA | VARIAVEL | não |
| Ganhos extras / Freelance | RECEITA | VARIAVEL | não |
| Rendimentos | RECEITA | VARIAVEL | não |
| Outras receitas | RECEITA | VARIAVEL | não |

### 4.3 Lançamentos (receitas e despesas)
- **RF09** — CRUD de lançamentos: descrição, valor, data, categoria, natureza, status, observação.
- **RF10** — O **tipo** do lançamento é herdado da categoria (não é informado pelo cliente).
- **RF11** — Se a **natureza** não for informada, usa a natureza padrão da categoria.
- **RF12** — Se o **status** não for informado: data ≤ hoje → `REALIZADO`; data > hoje → `PREVISTO`.
- **RF13** — A **competência** é calculada a partir da data (`YearMonth.from(data)`).
- **RF14** — Listagem paginada com filtros: `competencia`, `tipo`, `natureza`, `categoriaId`, `status`; ordenação padrão por data desc.
- **RF15** — Ação para **efetivar** um lançamento (`PREVISTO → REALIZADO`), opcionalmente ajustando valor e data efetivos.
- **RF16** — Lançamentos gerados por recorrência/parcelamento podem ser editados individualmente (ex.: conta de energia com valor diferente no mês) sem alterar a regra.

### 4.4 Recorrências
- **RF17** — CRUD de recorrências: descrição, categoria, natureza, valor, dia do mês (1–31), competência de início, competência de fim (opcional), ativa.
- **RF18** — Frequência fixa **mensal** no MVP.
- **RF19** — **Materialização**: o sistema gera o lançamento `PREVISTO` da recorrência para a competência corrente e a seguinte:
  - por um job agendado diário (01:00);
  - sob demanda, ao consultar resumo/lista de uma competência ≤ mês atual + 1.
  - A operação é **idempotente** (unicidade `recorrencia_id + competencia`).
- **RF20** — Quando o dia configurado não existe no mês (ex.: 31 em fevereiro), usar o **último dia do mês**.
- **RF21** — Alterar uma recorrência atualiza apenas os lançamentos **PREVISTOS futuros** (competência ≥ atual) **não editados manualmente**; os REALIZADOS nunca mudam.
- **RF22** — Encerrar/desativar uma recorrência **cancela** os lançamentos PREVISTOS futuros dela.

### 4.5 Parcelamentos (empréstimos e financiamentos)
- **RF23** — Cadastro de parcelamento: descrição, categoria (deve ser de despesa), valor da parcela, quantidade total de parcelas, número da parcela atual (para dívidas já em andamento, padrão 1), data da primeira parcela a gerar, valor total contratado (opcional, informativo).
- **RF24** — Na criação, o sistema **gera todos os lançamentos** restantes (`PREVISTO`, natureza `FIXA`), com descrição `"<descrição> (3/24)"`.
- **RF25** — **Quitação antecipada**: endpoint que cancela todas as parcelas PREVISTAS e, opcionalmente, cria um lançamento único de quitação com o valor informado.
- **RF26** — Consulta do parcelamento retorna: parcelas pagas, restantes, valor pago, saldo devedor estimado (parcelas restantes × valor da parcela) e data da última parcela.

### 4.6 Resumo e saldo mês a mês
- **RF27** — `GET /resumos/{competencia}` retorna para a competência:
  - total de receitas (fixas, variáveis), total de despesas (fixas, variáveis);
  - valores **realizados** e **previstos** separadamente;
  - saldo do mês (realizado e total), saldo acumulado;
  - quebra por categoria (valor e % do total de despesas);
  - situação do orçamento por categoria.
- **RF28** — `GET /resumos?de=YYYY-MM&ate=YYYY-MM` retorna a série mês a mês (máx. 36 meses) com receitas, despesas, saldo do mês e saldo acumulado.

### 4.7 Projeções e cenários
- **RF29** — `GET /projecoes?meses=N` (1–24, padrão = configuração do usuário) projeta a partir do **mês corrente**.
- **RF30** — Algoritmo detalhado na seção 5.3; retorna os cenários **BASE**, **OTIMISTA** e **PESSIMISTA**.
- **RF31** — Cada mês projetado informa a **confiabilidade** da estimativa de variáveis (`ALTA` com ≥ 3 meses de histórico, `MEDIA` com 1–2, `BAIXA` sem histórico).

### 4.8 Configuração financeira do usuário
- **RF32** — `GET/PUT /configuracao` com:

| Campo | Padrão | Faixa |
|---|---|---|
| `saldoInicial` | 0,00 | qualquer valor (pode ser negativo) |
| `competenciaSaldoInicial` | mês do cadastro | — |
| `mesesMediaVariaveis` | 3 | 1–12 |
| `horizonteProjecaoMeses` | 12 | 1–24 |
| `incluirReceitasVariaveisNaProjecao` | `false` (conservador) | — |
| `ajusteOtimistaPercentual` | 10 | 0–50 |
| `ajustePessimistaPercentual` | 15 | 0–100 |
| `percentualAlertaOrcamento` | 80 | 50–100 |

### 4.9 Orçamento por categoria
- **RF33** — CRUD de orçamento: categoria (somente despesa), valor limite mensal, competência de início.
- **RF34** — O orçamento vigente de uma categoria em um mês é o de **maior competência de início ≤ mês** (vale até ser substituído).
- **RF35** — Situação: `DENTRO` (< % de alerta), `ATENCAO` (≥ % de alerta e < 100%), `ESTOURADO` (≥ 100%). Considera despesas REALIZADAS + PREVISTAS do mês.

### 4.10 Metas financeiras
- **RF36** — CRUD de metas com dois tipos:
  - `TAXA_POUPANCA` — percentual da receita que o usuário quer poupar por mês (ex.: 20%). Progresso = taxa real do mês vs. alvo.
  - `VALOR_ACUMULADO` — valor alvo (ex.: R$ 10.000) e data alvo opcional. Progresso = saldo acumulado atual ÷ alvo; a **data prevista de atingimento** é o primeiro mês do cenário BASE em que o saldo acumulado projetado ≥ alvo (ou `null` se não atingir no horizonte).
- **RF37** — Meta de valor indica se está `NO_PRAZO`, `ATRASADA` (data prevista > data alvo) ou `INATINGIVEL_NO_HORIZONTE`.

### 4.11 Alertas
- **RF38** — `GET /alertas` calcula (não persiste) alertas para o mês corrente e o horizonte de projeção:

| Código | Regra | Severidade |
|---|---|---|
| `SALDO_MENSAL_NEGATIVO_PROJETADO` | Saldo do mês < 0 no cenário BASE | ALTA |
| `SALDO_ACUMULADO_NEGATIVO_PROJETADO` | Saldo acumulado < 0 no cenário BASE | CRITICA |
| `RISCO_CENARIO_PESSIMISTA` | Saldo acumulado < 0 apenas no PESSIMISTA | MEDIA |
| `ORCAMENTO_ATENCAO` | Categoria em `ATENCAO` no mês corrente | BAIXA |
| `ORCAMENTO_ESTOURADO` | Categoria em `ESTOURADO` no mês corrente | ALTA |
| `ENDIVIDAMENTO_ELEVADO` | Comprometimento com dívidas > 30% da receita | ALTA |
| `META_ATRASADA` | Meta de valor com situação `ATRASADA` | MEDIA |
| `LANCAMENTO_VENCIDO` | Despesa PREVISTA com data < hoje | MEDIA |

- Cada alerta tem: código, severidade, competência, mensagem legível em português e referência (id da categoria/meta/lançamento quando houver).

### 4.12 Indicadores de saúde financeira
- **RF39** — `GET /saude-financeira?competencia=YYYY-MM` (padrão: último mês fechado) retorna os indicadores da seção 5.4 e uma classificação geral.

---

## 5. Regras de negócio e cálculos

### 5.1 Regras gerais
- **RN01** — Valores monetários são sempre **positivos** no cadastro; o sinal é dado pelo tipo (RECEITA soma, DESPESA subtrai).
- **RN02** — Usar `BigDecimal` com **escala 2** e `RoundingMode.HALF_EVEN` em todos os cálculos; nunca `double`/`float`.
- **RN03** — Lançamentos `CANCELADO` são ignorados em **todos** os cálculos.
- **RN04** — Um usuário só acessa os próprios dados. Acesso a recurso de outro usuário retorna **404** (não 403, para não revelar a existência).
- **RN05** — Categoria inativa não pode receber novos lançamentos, recorrências ou parcelamentos.
- **RN06** — Natureza é independente do tipo: receitas também podem ser FIXAS (salário) ou VARIÁVEIS (bônus).
- **RN07** — "Mês fechado" = qualquer competência anterior ao mês corrente.

### 5.2 Saldos
```
receitas(m)        = Σ valor dos lançamentos RECEITA da competência m (status ≠ CANCELADO)
despesas(m)        = Σ valor dos lançamentos DESPESA da competência m (status ≠ CANCELADO)
saldoMes(m)        = receitas(m) − despesas(m)
saldoMesRealizado  = mesma conta considerando somente REALIZADO
saldoAcumulado(m)  = saldoInicial + Σ saldoMes(k), para competenciaSaldoInicial ≤ k ≤ m
```

### 5.3 Algoritmo de projeção
Para cada mês `m` de `mesCorrente` até `mesCorrente + N − 1`:

1. **Lançamentos existentes** em `m` (PREVISTO/REALIZADO): entram com seu valor real. Inclui parcelas já geradas e recorrências já materializadas.
2. **Recorrências ativas vigentes em `m`** que **ainda não têm** lançamento em `m`: entram com o valor da regra (cálculo virtual, sem persistir).
3. **Despesas variáveis estimadas** — por categoria de despesa com natureza VARIAVEL:
   `media(cat) = Σ despesas variáveis realizadas da categoria nos últimos K meses fechados ÷ K_disponível`
   onde `K = mesesMediaVariaveis` e `K_disponível` = meses fechados com qualquer lançamento do usuário (máx. K).
   Para o **mês corrente**, usar `max(media(cat) − jaLancado(cat, m), 0)` adicional, para não contar em dobro o que já foi gasto. Para meses futuros, usar `max(media(cat), lancadoPrevisto(cat, m))`.
4. **Receitas variáveis estimadas** — somente se `incluirReceitasVariaveisNaProjecao = true`, mesma lógica do passo 3.
5. **Cenários** (aplicados somente sobre os valores **estimados** dos passos 3 e 4):

| Cenário | Despesas variáveis estimadas | Receitas variáveis estimadas |
|---|---|---|
| BASE | × 1 | × 1 |
| OTIMISTA | × (1 − ajusteOtimista%) | × 1 |
| PESSIMISTA | × (1 + ajustePessimista%) | **zeradas** |

6. **Saldo acumulado projetado**: parte do saldo acumulado até o mês anterior ao corrente (real) e soma os saldos projetados mês a mês.

**Exemplo:** salário fixo R$ 6.000; aluguel R$ 1.800; parcela financiamento R$ 900 (até 06/2027); academia R$ 120; média de variáveis R$ 2.200; saldo acumulado em 11/2026 = R$ 1.500.
- 12/2026 BASE: 6.000 − (1.800 + 900 + 120 + 2.200) = **+980** → acumulado 2.480
- 12/2026 PESSIMISTA: variáveis 2.200 × 1,15 = 2.530 → saldo **+650**
- 07/2027 BASE (financiamento quitado): saldo do mês sobe para **+1.880**

### 5.4 Indicadores de saúde financeira
Calculados sobre a competência `m` (receitas/despesas totais, não canceladas):

| Indicador | Fórmula | Saudável | Atenção | Crítico |
|---|---|---|---|---|
| Taxa de poupança | `saldoMes ÷ receitas` | ≥ 20% | 10% a < 20% | < 10% |
| Comprometimento com custos fixos | `despesasFixas ÷ receitas` | ≤ 50% | > 50% e ≤ 70% | > 70% |
| Comprometimento com dívidas | `despesas de categorias divida ÷ receitas` | ≤ 30% | > 30% e ≤ 40% | > 40% |
| Reserva de emergência (meses) | `saldoAcumulado ÷ média das despesas dos últimos K meses fechados` | ≥ 6 | ≥ 3 e < 6 | < 3 |

- Se `receitas = 0`: indicadores percentuais retornam `null` e classificação `CRITICO`.
- **Classificação geral**: pontos SAUDAVEL = 2, ATENCAO = 1, CRITICO = 0; `score = Σ pontos ÷ 8 × 100`.
  `score ≥ 75 → SAUDAVEL`, `40 ≤ score < 75 → ATENCAO`, `< 40 → CRITICO`.
- Os limites ficam em uma classe de configuração (`application.yml`, prefixo `financas.saude`), não hardcoded.

---

## 6. Requisitos não funcionais

| ID | Requisito |
|---|---|
| RNF01 | Java **21** (LTS), Spring Boot **3.5.x** (ou a linha estável mais recente compatível com todas as dependências), Maven |
| RNF02 | Arquitetura em camadas **MVC**: Controller (REST) → Service (regras) → Repository (JPA). Controllers sem regra de negócio |
| RNF03 | Tempo de resposta p95 < 300 ms para resumo mensal e < 800 ms para projeção de 24 meses com 5.000 lançamentos |
| RNF04 | Senhas com **BCrypt**; segredo JWT via variável de ambiente; nenhum segredo versionado |
| RNF05 | Erros no formato **RFC 9457 (ProblemDetail)** |
| RNF06 | Documentação **OpenAPI 3** via springdoc (Swagger UI em `/swagger-ui.html`) |
| RNF07 | Cobertura de testes ≥ **80%** nas classes de `service` (JaCoCo) |
| RNF08 | Migrações de banco versionadas com **Flyway**; `ddl-auto=validate` |
| RNF09 | Logs estruturados; nunca logar senha, token ou valores de corpo de requisição de autenticação |
| RNF10 | Health check via Actuator (`/actuator/health`) |
| RNF11 | Datas no padrão ISO-8601; fuso padrão `America/Sao_Paulo` (configurável) |
| RNF12 | API versionada no path: `/api/v1` |

---

## 7. Arquitetura técnica

### 7.1 Stack
| Item | Escolha |
|---|---|
| Linguagem | Java 21 |
| Framework | Spring Boot (Web, Data JPA, Validation, Security, OAuth2 Resource Server, Actuator) |
| JWT | `spring-boot-starter-oauth2-resource-server` + `NimbusJwtEncoder` (HS256) — sem bibliotecas JWT de terceiros |
| Banco | **PostgreSQL 16** (perfil `prod`/`docker`), **H2** em modo PostgreSQL (perfil `dev` e testes unitários) |
| Migrações | Flyway (SQL compatível com PostgreSQL e H2 em `MODE=PostgreSQL`) |
| Mapeamento | MapStruct |
| Boilerplate | Lombok apenas em entidades (`@Getter`, `@Setter`, `@NoArgsConstructor`); DTOs como **records** |
| Documentação | springdoc-openapi-starter-webmvc-ui |
| Testes | JUnit 5, Mockito, AssertJ, Spring Boot Test, MockMvc, **Testcontainers (PostgreSQL)** |
| Qualidade | JaCoCo; Spotless (google-java-format) opcional |
| Contêiner | Dockerfile multi-stage + `docker-compose.yml` (app + postgres) |

### 7.2 Estrutura de pacotes (MVC por camadas)
```
br.com.financas
├── FinancasApplication.java
├── config/            # OpenApiConfig, ClockConfig (Clock injetável), SaudeFinanceiraProperties, SchedulingConfig
├── security/          # SecurityConfig, JwtService, UsuarioAutenticado (helper p/ obter usuário logado)
├── controller/        # AuthController, CategoriaController, LancamentoController, RecorrenciaController,
│                      # ParcelamentoController, ResumoController, ProjecaoController, OrcamentoController,
│                      # MetaController, AlertaController, SaudeFinanceiraController, ConfiguracaoController
├── service/           # Regras de negócio (uma classe por agregado) + ProjecaoService, SaldoService,
│                      # MaterializacaoRecorrenciaService, AlertaService, SaudeFinanceiraService
├── repository/        # Interfaces Spring Data JPA + consultas agregadas (JPQL/projections)
├── model/
│   ├── entity/        # Entidades JPA
│   └── enums/         # TipoLancamento, Natureza, StatusLancamento, TipoMeta, Severidade, Classificacao...
├── dto/
│   ├── request/       # records com Bean Validation
│   └── response/      # records de saída
├── mapper/            # Interfaces MapStruct
├── scheduler/         # RecorrenciaScheduler
└── exception/         # GlobalExceptionHandler (@RestControllerAdvice), RecursoNaoEncontradoException,
                       # RegraNegocioException, ConflitoException
```

**Regras de camada:**
- Controller: recebe DTO, valida (`@Valid`), chama Service, devolve DTO. Nunca expõe entidade.
- Service: `@Transactional`, contém toda a regra; recebe o `usuarioId` explicitamente.
- Repository: todas as consultas filtram por `usuario_id`.
- Usar `java.time.Clock` injetado em vez de `LocalDate.now()` para permitir testes determinísticos.

### 7.3 Modelo de dados

```mermaid
erDiagram
    USUARIO ||--|| CONFIGURACAO_FINANCEIRA : possui
    USUARIO ||--o{ CATEGORIA : possui
    USUARIO ||--o{ LANCAMENTO : registra
    USUARIO ||--o{ RECORRENCIA : define
    USUARIO ||--o{ PARCELAMENTO : contrata
    USUARIO ||--o{ ORCAMENTO : define
    USUARIO ||--o{ META : define
    CATEGORIA ||--o{ LANCAMENTO : classifica
    CATEGORIA ||--o{ RECORRENCIA : classifica
    CATEGORIA ||--o{ PARCELAMENTO : classifica
    CATEGORIA ||--o{ ORCAMENTO : limita
    RECORRENCIA ||--o{ LANCAMENTO : gera
    PARCELAMENTO ||--o{ LANCAMENTO : gera
```

**Tabelas (PostgreSQL):**

`usuario`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| nome | VARCHAR(120) | NOT NULL |
| email | VARCHAR(160) | NOT NULL, UNIQUE (lower) |
| senha_hash | VARCHAR(100) | NOT NULL |
| criado_em | TIMESTAMP | NOT NULL |

`configuracao_financeira`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id | BIGINT | FK, UNIQUE |
| saldo_inicial | NUMERIC(15,2) | NOT NULL DEFAULT 0 |
| competencia_saldo_inicial | CHAR(7) | NOT NULL (`YYYY-MM`) |
| meses_media_variaveis | SMALLINT | NOT NULL DEFAULT 3 |
| horizonte_projecao_meses | SMALLINT | NOT NULL DEFAULT 12 |
| incluir_receitas_variaveis | BOOLEAN | NOT NULL DEFAULT FALSE |
| ajuste_otimista_pct | NUMERIC(5,2) | NOT NULL DEFAULT 10 |
| ajuste_pessimista_pct | NUMERIC(5,2) | NOT NULL DEFAULT 15 |
| alerta_orcamento_pct | NUMERIC(5,2) | NOT NULL DEFAULT 80 |

`categoria`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id | BIGINT | FK NOT NULL |
| nome | VARCHAR(60) | NOT NULL |
| tipo | VARCHAR(10) | `RECEITA`/`DESPESA` |
| natureza_padrao | VARCHAR(10) | `FIXA`/`VARIAVEL` |
| divida | BOOLEAN | NOT NULL DEFAULT FALSE |
| ativa | BOOLEAN | NOT NULL DEFAULT TRUE |
| | | UNIQUE (usuario_id, tipo, lower(nome)) |

`lancamento`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id | BIGINT | FK NOT NULL |
| categoria_id | BIGINT | FK NOT NULL |
| tipo | VARCHAR(10) | NOT NULL (desnormalizado da categoria para agregações) |
| natureza | VARCHAR(10) | NOT NULL |
| descricao | VARCHAR(120) | NOT NULL |
| valor | NUMERIC(15,2) | NOT NULL, CHECK > 0 |
| data | DATE | NOT NULL |
| competencia | CHAR(7) | NOT NULL |
| status | VARCHAR(10) | NOT NULL |
| observacao | VARCHAR(500) | NULL |
| recorrencia_id | BIGINT | FK NULL |
| parcelamento_id | BIGINT | FK NULL |
| numero_parcela | SMALLINT | NULL |
| editado_manualmente | BOOLEAN | NOT NULL DEFAULT FALSE |
| criado_em / atualizado_em | TIMESTAMP | NOT NULL |
| | | UNIQUE (recorrencia_id, competencia) |
| | | ÍNDICES: (usuario_id, competencia), (usuario_id, categoria_id, competencia) |

`recorrencia`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id, categoria_id | BIGINT | FK NOT NULL |
| natureza | VARCHAR(10) | NOT NULL |
| descricao | VARCHAR(120) | NOT NULL |
| valor | NUMERIC(15,2) | CHECK > 0 |
| dia_vencimento | SMALLINT | CHECK 1..31 |
| competencia_inicio | CHAR(7) | NOT NULL |
| competencia_fim | CHAR(7) | NULL |
| ativa | BOOLEAN | NOT NULL DEFAULT TRUE |

`parcelamento`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id, categoria_id | BIGINT | FK NOT NULL |
| descricao | VARCHAR(120) | NOT NULL |
| valor_parcela | NUMERIC(15,2) | CHECK > 0 |
| total_parcelas | SMALLINT | CHECK 1..600 |
| parcela_inicial | SMALLINT | CHECK ≥ 1 e ≤ total_parcelas |
| data_primeira_parcela | DATE | NOT NULL |
| valor_contratado | NUMERIC(15,2) | NULL |
| status | VARCHAR(10) | `ATIVO`/`QUITADO`/`ENCERRADO` |

`orcamento`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id, categoria_id | BIGINT | FK NOT NULL |
| valor_limite | NUMERIC(15,2) | CHECK > 0 |
| competencia_inicio | CHAR(7) | NOT NULL |
| | | UNIQUE (usuario_id, categoria_id, competencia_inicio) |

`meta`
| coluna | tipo | restrição |
|---|---|---|
| id | BIGSERIAL | PK |
| usuario_id | BIGINT | FK NOT NULL |
| nome | VARCHAR(80) | NOT NULL |
| tipo | VARCHAR(20) | `TAXA_POUPANCA`/`VALOR_ACUMULADO` |
| percentual_alvo | NUMERIC(5,2) | obrigatório se TAXA_POUPANCA |
| valor_alvo | NUMERIC(15,2) | obrigatório se VALOR_ACUMULADO |
| data_alvo | DATE | NULL |
| ativa | BOOLEAN | NOT NULL DEFAULT TRUE |

> Competência é persistida como `CHAR(7)` (`YYYY-MM`) e mapeada para `java.time.YearMonth` com um `AttributeConverter`.

### 7.4 Migrações Flyway
```
V1__create_usuario_configuracao.sql
V2__create_categoria.sql
V3__create_recorrencia_parcelamento.sql
V4__create_lancamento.sql
V5__create_orcamento_meta.sql
```
As categorias padrão **não** ficam em migração; são criadas pelo `CategoriaService.criarPadroes(usuario)` no cadastro (lista em um `enum CategoriaPadrao`).

---

## 8. Contrato da API (`/api/v1`)

Todas as rotas exigem `Authorization: Bearer <jwt>`, exceto `/auth/**`, `/actuator/health` e Swagger.

| Método | Rota | Descrição | Status |
|---|---|---|---|
| POST | `/auth/registrar` | Cadastro de usuário | 201 |
| POST | `/auth/login` | Retorna `{ accessToken, tokenType, expiresIn }` | 200 |
| GET | `/me` | Usuário autenticado | 200 |
| GET/PUT | `/configuracao` | Configuração financeira | 200 |
| GET | `/categorias?tipo=&ativa=` | Lista categorias | 200 |
| POST | `/categorias` | Cria | 201 |
| PUT | `/categorias/{id}` | Atualiza | 200 |
| PATCH | `/categorias/{id}/desativar` · `/ativar` | Altera status | 204 |
| GET | `/lancamentos?competencia=&tipo=&natureza=&categoriaId=&status=&page=&size=` | Lista paginada | 200 |
| GET | `/lancamentos/{id}` | Detalhe | 200 |
| POST | `/lancamentos` | Cria | 201 |
| PUT | `/lancamentos/{id}` | Atualiza (marca `editado_manualmente` se gerado) | 200 |
| PATCH | `/lancamentos/{id}/efetivar` | `PREVISTO → REALIZADO` | 200 |
| PATCH | `/lancamentos/{id}/cancelar` | Cancela | 204 |
| DELETE | `/lancamentos/{id}` | Exclui (somente avulsos) | 204 |
| GET/POST | `/recorrencias` | Lista / cria | 200/201 |
| GET/PUT/DELETE | `/recorrencias/{id}` | Detalhe / atualiza / encerra (soft) | 200/200/204 |
| GET/POST | `/parcelamentos` | Lista / cria (gera parcelas) | 200/201 |
| GET | `/parcelamentos/{id}` | Detalhe + parcelas + saldo devedor | 200 |
| POST | `/parcelamentos/{id}/quitar` | Quitação antecipada `{ valorQuitacao?, data }` | 200 |
| GET | `/resumos/{competencia}` | Resumo do mês | 200 |
| GET | `/resumos?de=&ate=` | Série mês a mês | 200 |
| GET | `/projecoes?meses=` | Projeção com cenários | 200 |
| GET/POST | `/orcamentos` | Lista / cria | 200/201 |
| PUT/DELETE | `/orcamentos/{id}` | Atualiza / remove | 200/204 |
| GET/POST | `/metas` | Lista (com progresso) / cria | 200/201 |
| PUT/DELETE | `/metas/{id}` | Atualiza / remove | 200/204 |
| GET | `/alertas` | Alertas calculados | 200 |
| GET | `/saude-financeira?competencia=` | Indicadores e classificação | 200 |

### 8.1 Exemplos de payload

**POST `/lancamentos`**
```json
{
  "descricao": "Conta de luz",
  "valor": 245.90,
  "data": "2026-12-10",
  "categoriaId": 4,
  "natureza": "FIXA",
  "status": "PREVISTO",
  "observacao": "Bandeira amarela"
}
```

**POST `/parcelamentos`**
```json
{
  "descricao": "Financiamento do carro",
  "categoriaId": 3,
  "valorParcela": 900.00,
  "totalParcelas": 48,
  "parcelaInicial": 30,
  "dataPrimeiraParcela": "2026-12-15",
  "valorContratado": 38000.00
}
```

**GET `/resumos/2026-12`**
```json
{
  "competencia": "2026-12",
  "receitas": { "total": 6500.00, "fixas": 6000.00, "variaveis": 500.00, "realizado": 6000.00, "previsto": 500.00 },
  "despesas": { "total": 4870.00, "fixas": 2820.00, "variaveis": 2050.00, "realizado": 3100.00, "previsto": 1770.00 },
  "saldoMes": 1630.00,
  "saldoMesRealizado": 2900.00,
  "saldoAcumulado": 3130.00,
  "porCategoria": [
    { "categoriaId": 1, "nome": "Aluguel", "tipo": "DESPESA", "natureza": "FIXA", "valor": 1800.00, "percentualDespesas": 36.96 }
  ],
  "orcamentos": [
    { "categoriaId": 10, "nome": "Alimentação", "limite": 1500.00, "gasto": 1320.00, "percentualUsado": 88.00, "situacao": "ATENCAO" }
  ]
}
```

**GET `/projecoes?meses=3`**
```json
{
  "geradoEm": "2026-12-06T08:00:00-03:00",
  "saldoAcumuladoInicial": 1500.00,
  "parametros": { "mesesMediaVariaveis": 3, "incluirReceitasVariaveis": false, "ajusteOtimistaPct": 10, "ajustePessimistaPct": 15 },
  "cenarios": {
    "BASE": [
      {
        "competencia": "2026-12",
        "receitasFixas": 6000.00, "receitasVariaveis": 0.00,
        "despesasFixas": 2820.00, "despesasVariaveis": 2200.00,
        "saldoMes": 980.00, "saldoAcumulado": 2480.00,
        "confiabilidade": "ALTA"
      }
    ],
    "OTIMISTA": [ "..." ],
    "PESSIMISTA": [ "..." ]
  },
  "resumo": {
    "menorSaldoAcumuladoBase": { "competencia": "2026-12", "valor": 2480.00 },
    "mesesComSaldoNegativoBase": []
  }
}
```

**GET `/saude-financeira?competencia=2026-11`**
```json
{
  "competencia": "2026-11",
  "indicadores": [
    { "codigo": "TAXA_POUPANCA", "valor": 16.30, "unidade": "PERCENTUAL", "classificacao": "ATENCAO" },
    { "codigo": "COMPROMETIMENTO_FIXOS", "valor": 47.00, "unidade": "PERCENTUAL", "classificacao": "SAUDAVEL" },
    { "codigo": "COMPROMETIMENTO_DIVIDAS", "valor": 15.00, "unidade": "PERCENTUAL", "classificacao": "SAUDAVEL" },
    { "codigo": "RESERVA_EMERGENCIA", "valor": 0.30, "unidade": "MESES", "classificacao": "CRITICO" }
  ],
  "score": 62.5,
  "classificacaoGeral": "ATENCAO"
}
```

**Erro (ProblemDetail)**
```json
{
  "type": "https://api.financas.local/erros/regra-negocio",
  "title": "Regra de negócio violada",
  "status": 422,
  "detail": "A categoria 'Academia' está inativa e não pode receber lançamentos.",
  "instance": "/api/v1/lancamentos",
  "codigo": "CATEGORIA_INATIVA"
}
```

### 8.2 Mapa de erros
| Situação | HTTP |
|---|---|
| Validação de campos (`@Valid`) | 400 (com lista `errors[{campo, mensagem}]`) |
| Sem token / token inválido | 401 |
| Recurso inexistente ou de outro usuário | 404 |
| E-mail já cadastrado, nome de categoria duplicado | 409 |
| Regra de negócio (categoria inativa, tipo incompatível, excluir lançamento gerado) | 422 |

---

## 9. Segurança
- `SecurityFilterChain` stateless, CSRF desabilitado (API stateless com bearer token), CORS configurável por propriedade `financas.cors.allowed-origins`.
- JWT HS256 com `sub = usuarioId`, claim `email`, `exp` de 60 min. Segredo em `JWT_SECRET` (mín. 32 bytes).
- Obter o usuário logado sempre pelo token (`@AuthenticationPrincipal Jwt`) — **nunca** aceitar `usuarioId` vindo do corpo/rota.
- Mensagem genérica no login inválido ("Credenciais inválidas"), sem diferenciar e-mail inexistente de senha errada.
- Validação de entrada em todos os DTOs (tamanhos, `@Positive`, `@Digits(integer=13, fraction=2)`, datas).

---

## 10. Configuração e execução

**Perfis:**
| Perfil | Banco | Uso |
|---|---|---|
| `dev` (padrão) | H2 em memória, `MODE=PostgreSQL`, console H2 habilitado | desenvolvimento local |
| `docker` / `prod` | PostgreSQL via variáveis `DB_URL`, `DB_USER`, `DB_PASSWORD` | contêiner / produção |
| `test` | H2 (unitários) e Testcontainers (integração) | testes |

**Variáveis de ambiente:** `JWT_SECRET`, `JWT_EXPIRATION_MINUTES`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `APP_TIMEZONE`, `CORS_ALLOWED_ORIGINS`.

**Comandos esperados:**
```bash
./mvnw spring-boot:run                 # perfil dev com H2
docker compose up --build              # app + PostgreSQL
./mvnw verify                          # testes + relatório JaCoCo
```

---

## 11. Estratégia de testes
| Camada | Tipo | Ferramentas | Foco |
|---|---|---|---|
| Service | Unitário | JUnit 5 + Mockito + `Clock.fixed` | **Todas** as regras das seções 4 e 5 |
| Repository | Integração | `@DataJpaTest` + Testcontainers | Consultas agregadas e restrições únicas |
| Controller | Slice | `@WebMvcTest` + MockMvc | Status HTTP, validação, ProblemDetail, segurança |
| Ponta a ponta | Integração | `@SpringBootTest` + Testcontainers | Fluxo: registrar → login → lançar → resumo → projeção |

**Cenários obrigatórios:**
- Saldo mensal e acumulado com saldo inicial, incluindo lançamento CANCELADO ignorado;
- Recorrência dia 31 em fevereiro → último dia do mês;
- Materialização idempotente (rodar 2x não duplica);
- Alterar recorrência não altera REALIZADOS nem `editado_manualmente`;
- Parcelamento iniciando na parcela 30/48 gera 19 lançamentos;
- Quitação cancela parcelas previstas;
- Projeção: média com 0, 1 e ≥ 3 meses de histórico (confiabilidade);
- Projeção não conta em dobro recorrência já materializada;
- Cenários otimista/pessimista aplicados só sobre valores estimados;
- Orçamento vigente pela maior competência de início ≤ mês;
- Indicadores com receita zero;
- Isolamento: usuário A recebe 404 ao acessar recurso do usuário B.

---

## 12. Plano de implementação (para o Claude Code)

Implementar em fases, com testes ao final de cada uma. **Não avançar de fase com testes falhando.**

| Fase | Entregas | Critério de aceite |
|---|---|---|
| **0. Setup** | Projeto Maven, dependências, perfis, Dockerfile, docker-compose, Flyway V1–V5, `GlobalExceptionHandler`, OpenAPI, `Clock` bean | `./mvnw verify` verde; app sobe nos perfis `dev` e `docker` |
| **1. Auth** | Usuário, registro, login JWT, `/me`, configuração padrão, categorias padrão | Testes de registro/login/401/409 |
| **2. Categorias e lançamentos** | CRUD categorias e lançamentos, filtros, paginação, efetivar, cancelar | US02, US03, US13, US14 |
| **3. Recorrências e parcelamentos** | CRUD, materialização (job + sob demanda), geração de parcelas, quitação | US04, US05 e cenários da seção 11 |
| **4. Resumos e saldos** | `SaldoService`, `/resumos/{competencia}`, `/resumos?de&ate` | US06, US07 |
| **5. Projeções** | `ProjecaoService` com cenários e confiabilidade | US08 e exemplo da seção 5.3 reproduzido em teste |
| **6. Orçamento, metas, alertas e saúde** | CRUDs, `AlertaService`, `SaudeFinanceiraService` | US09–US12 |
| **7. Acabamento** | README (como rodar, exemplos curl), coleção de requisições `.http`, revisão de cobertura ≥ 80% em services | Checklist da seção 13 |

### 12.1 Convenções de código
- Nomes de domínio em **português** (classes, campos, endpoints); termos técnicos do framework em inglês.
- DTOs: `XxxRequest` / `XxxResponse` (records). Entidades sem sufixo.
- Um `Service` por agregado; serviços de cálculo (`SaldoService`, `ProjecaoService`) não fazem escrita.
- Agregações (somas por competência/categoria) feitas no banco via JPQL com projeções — não carregar todos os lançamentos em memória para somar.
- Métodos de service recebem `Long usuarioId` como primeiro parâmetro.
- Sem `System.out`; usar SLF4J.
- Commits pequenos por fase (Conventional Commits).

---

## 13. Definição de pronto (DoD)
- [ ] Todos os endpoints da seção 8 implementados e documentados no Swagger
- [ ] Regras RN01–RN07 e RF01–RF39 cobertas por testes
- [ ] Cobertura ≥ 80% em `service`
- [ ] `docker compose up` sobe app + PostgreSQL e migrações rodam sem erro
- [ ] README com instruções de execução e exemplos
- [ ] Nenhum segredo no repositório
- [ ] Isolamento entre usuários validado em teste de integração

---

## 14. Evoluções futuras (backlog)
- Front-end (web/mobile) consumindo esta API;
- Importação de extratos (OFX/CSV) e Open Finance;
- Cartão de crédito com fatura, fechamento e parcelamento de compras;
- Refresh token, recuperação de senha e 2FA;
- Notificações (e-mail/push) dos alertas;
- Frequências de recorrência além de mensal (semanal, anual);
- Projeção com sazonalidade (ex.: IPVA/IPTU em janeiro, 13º salário em dezembro);
- Exportação de relatórios (PDF/Excel).
