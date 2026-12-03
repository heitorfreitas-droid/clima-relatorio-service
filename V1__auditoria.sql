CREATE SCHEMA IF NOT EXISTS relatorios;

-- Trilha de auditoria central: eventos enviados pelos microsserviços e emissões de relatório.
-- "responsavel" vem sempre do JWT de quem fez a operação, nunca do corpo da requisição.
CREATE TABLE relatorios.evento_auditoria (
    id          UUID PRIMARY KEY,
    servico     VARCHAR(80)  NOT NULL,
    acao        VARCHAR(60)  NOT NULL,
    entidade    VARCHAR(80)  NOT NULL,
    entidade_id VARCHAR(80),
    responsavel VARCHAR(254) NOT NULL,
    descricao   TEXT,
    detalhes    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    ip_origem   VARCHAR(64),
    ocorrido_em TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_auditoria_ocorrido ON relatorios.evento_auditoria (ocorrido_em DESC);
CREATE INDEX idx_auditoria_entidade ON relatorios.evento_auditoria (entidade, entidade_id, ocorrido_em);
CREATE INDEX idx_auditoria_responsavel ON relatorios.evento_auditoria (lower(responsavel));
CREATE INDEX idx_auditoria_servico_acao ON relatorios.evento_auditoria (servico, acao);

-- Registro de auditoria é somente inclusão: UPDATE e DELETE são bloqueados no próprio banco.
CREATE OR REPLACE FUNCTION relatorios.impedir_alteracao_auditoria() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Registros de auditoria são imutáveis (operação % bloqueada)', TG_OP;
END;
$$;

CREATE TRIGGER trg_auditoria_imutavel
    BEFORE UPDATE OR DELETE ON relatorios.evento_auditoria
    FOR EACH ROW EXECUTE FUNCTION relatorios.impedir_alteracao_auditoria();
