CREATE TABLE lancamento (
    id                  BIGSERIAL PRIMARY KEY,
    usuario_id          BIGINT        NOT NULL,
    categoria_id        BIGINT        NOT NULL,
    tipo                VARCHAR(10)   NOT NULL,
    natureza            VARCHAR(10)   NOT NULL,
    descricao           VARCHAR(120)  NOT NULL,
    valor               NUMERIC(15,2) NOT NULL,
    data                DATE          NOT NULL,
    competencia         CHAR(7)       NOT NULL,
    status              VARCHAR(10)   NOT NULL,
    observacao          VARCHAR(500),
    recorrencia_id      BIGINT,
    parcelamento_id     BIGINT,
    numero_parcela      SMALLINT,
    editado_manualmente BOOLEAN       NOT NULL DEFAULT FALSE,
    criado_em           TIMESTAMP     NOT NULL,
    atualizado_em       TIMESTAMP     NOT NULL,
    CONSTRAINT fk_lancamento_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_lancamento_categoria FOREIGN KEY (categoria_id) REFERENCES categoria (id),
    CONSTRAINT fk_lancamento_recorrencia FOREIGN KEY (recorrencia_id) REFERENCES recorrencia (id),
    CONSTRAINT fk_lancamento_parcelamento FOREIGN KEY (parcelamento_id) REFERENCES parcelamento (id),
    CONSTRAINT ck_lancamento_tipo CHECK (tipo IN ('RECEITA', 'DESPESA')),
    CONSTRAINT ck_lancamento_natureza CHECK (natureza IN ('FIXA', 'VARIAVEL')),
    CONSTRAINT ck_lancamento_status CHECK (status IN ('PREVISTO', 'REALIZADO', 'CANCELADO')),
    CONSTRAINT ck_lancamento_valor CHECK (valor > 0),
    CONSTRAINT uk_lancamento_recorrencia_competencia UNIQUE (recorrencia_id, competencia)
);

CREATE INDEX ix_lancamento_usuario_competencia ON lancamento (usuario_id, competencia);
CREATE INDEX ix_lancamento_usuario_categoria_competencia ON lancamento (usuario_id, categoria_id, competencia);
CREATE INDEX ix_lancamento_parcelamento ON lancamento (parcelamento_id);
