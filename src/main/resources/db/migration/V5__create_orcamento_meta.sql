CREATE TABLE orcamento (
    id                 BIGSERIAL PRIMARY KEY,
    usuario_id         BIGINT        NOT NULL,
    categoria_id       BIGINT        NOT NULL,
    valor_limite       NUMERIC(15,2) NOT NULL,
    competencia_inicio CHAR(7)       NOT NULL,
    CONSTRAINT fk_orcamento_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_orcamento_categoria FOREIGN KEY (categoria_id) REFERENCES categoria (id),
    CONSTRAINT ck_orcamento_valor CHECK (valor_limite > 0),
    CONSTRAINT uk_orcamento_categoria_competencia UNIQUE (usuario_id, categoria_id, competencia_inicio)
);

CREATE TABLE meta (
    id              BIGSERIAL PRIMARY KEY,
    usuario_id      BIGINT       NOT NULL,
    nome            VARCHAR(80)  NOT NULL,
    tipo            VARCHAR(20)  NOT NULL,
    percentual_alvo NUMERIC(5,2),
    valor_alvo      NUMERIC(15,2),
    data_alvo       DATE,
    ativa           BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_meta_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT ck_meta_tipo CHECK (tipo IN ('TAXA_POUPANCA', 'VALOR_ACUMULADO'))
);
