CREATE TABLE recorrencia (
    id                 BIGSERIAL PRIMARY KEY,
    usuario_id         BIGINT        NOT NULL,
    categoria_id       BIGINT        NOT NULL,
    natureza           VARCHAR(10)   NOT NULL,
    descricao          VARCHAR(120)  NOT NULL,
    valor              NUMERIC(15,2) NOT NULL,
    dia_vencimento     SMALLINT      NOT NULL,
    competencia_inicio CHAR(7)       NOT NULL,
    competencia_fim    CHAR(7),
    ativa              BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_recorrencia_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_recorrencia_categoria FOREIGN KEY (categoria_id) REFERENCES categoria (id),
    CONSTRAINT ck_recorrencia_natureza CHECK (natureza IN ('FIXA', 'VARIAVEL')),
    CONSTRAINT ck_recorrencia_valor CHECK (valor > 0),
    CONSTRAINT ck_recorrencia_dia CHECK (dia_vencimento BETWEEN 1 AND 31)
);

CREATE TABLE parcelamento (
    id                    BIGSERIAL PRIMARY KEY,
    usuario_id            BIGINT        NOT NULL,
    categoria_id          BIGINT        NOT NULL,
    descricao             VARCHAR(120)  NOT NULL,
    valor_parcela         NUMERIC(15,2) NOT NULL,
    total_parcelas        SMALLINT      NOT NULL,
    parcela_inicial       SMALLINT      NOT NULL,
    data_primeira_parcela DATE          NOT NULL,
    valor_contratado      NUMERIC(15,2),
    status                VARCHAR(10)   NOT NULL,
    CONSTRAINT fk_parcelamento_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_parcelamento_categoria FOREIGN KEY (categoria_id) REFERENCES categoria (id),
    CONSTRAINT ck_parcelamento_valor CHECK (valor_parcela > 0),
    CONSTRAINT ck_parcelamento_total CHECK (total_parcelas BETWEEN 1 AND 600),
    CONSTRAINT ck_parcelamento_inicial CHECK (parcela_inicial >= 1 AND parcela_inicial <= total_parcelas),
    CONSTRAINT ck_parcelamento_status CHECK (status IN ('ATIVO', 'QUITADO', 'ENCERRADO'))
);
