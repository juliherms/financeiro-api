CREATE TABLE usuario (
    id          BIGSERIAL PRIMARY KEY,
    nome        VARCHAR(120) NOT NULL,
    email       VARCHAR(160) NOT NULL,
    senha_hash  VARCHAR(100) NOT NULL,
    criado_em   TIMESTAMP    NOT NULL,
    CONSTRAINT uk_usuario_email UNIQUE (email)
);

CREATE TABLE configuracao_financeira (
    id                         BIGSERIAL PRIMARY KEY,
    usuario_id                 BIGINT        NOT NULL,
    saldo_inicial              NUMERIC(15,2) NOT NULL DEFAULT 0,
    competencia_saldo_inicial  CHAR(7)       NOT NULL,
    meses_media_variaveis      SMALLINT      NOT NULL DEFAULT 3,
    horizonte_projecao_meses   SMALLINT      NOT NULL DEFAULT 12,
    incluir_receitas_variaveis BOOLEAN       NOT NULL DEFAULT FALSE,
    ajuste_otimista_pct        NUMERIC(5,2)  NOT NULL DEFAULT 10,
    ajuste_pessimista_pct      NUMERIC(5,2)  NOT NULL DEFAULT 15,
    alerta_orcamento_pct       NUMERIC(5,2)  NOT NULL DEFAULT 80,
    CONSTRAINT uk_config_usuario UNIQUE (usuario_id),
    CONSTRAINT fk_config_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id)
);
