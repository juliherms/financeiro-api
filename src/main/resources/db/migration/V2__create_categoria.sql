-- nome_normalizado = lower(trim(nome)); mantido pela aplicação (H2 não suporta índice funcional).
CREATE TABLE categoria (
    id               BIGSERIAL PRIMARY KEY,
    usuario_id       BIGINT      NOT NULL,
    nome             VARCHAR(60) NOT NULL,
    nome_normalizado VARCHAR(60) NOT NULL,
    tipo             VARCHAR(10) NOT NULL,
    natureza_padrao  VARCHAR(10) NOT NULL,
    divida           BOOLEAN     NOT NULL DEFAULT FALSE,
    ativa            BOOLEAN     NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_categoria_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT ck_categoria_tipo CHECK (tipo IN ('RECEITA', 'DESPESA')),
    CONSTRAINT ck_categoria_natureza CHECK (natureza_padrao IN ('FIXA', 'VARIAVEL')),
    CONSTRAINT uk_categoria_usuario_tipo_nome UNIQUE (usuario_id, tipo, nome_normalizado)
);
