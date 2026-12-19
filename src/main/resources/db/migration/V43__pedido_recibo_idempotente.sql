-- A identidade do pedido pertence ao circuito financeiro legado.
CREATE TABLE recibo_pedido_idempotente (
    id uuid PRIMARY KEY,
    utilizador_codigo varchar(20) NOT NULL REFERENCES utilizador(codigo),
    resumo_pedido varchar(64) NOT NULL CHECK (resumo_pedido ~ '^[0-9a-f]{64}$'),
    documento_id bigint NOT NULL UNIQUE REFERENCES documento_financeiro(id),
    criado_em timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE FUNCTION recibo_pedido_idempotente_imutavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'A identidade do pedido de recibo é imutável';
END $$;
CREATE TRIGGER recibo_pedido_idempotente_imutavel
    BEFORE UPDATE OR DELETE ON recibo_pedido_idempotente
    FOR EACH ROW EXECUTE FUNCTION recibo_pedido_idempotente_imutavel();

-- A recuperação encerra uma chave sem emissão sob a mesma trava do emissor.
-- Uma repetição atrasada não pode emitir depois de ser permitida nova tentativa.
CREATE TABLE recibo_pedido_encerrado (
    id uuid PRIMARY KEY,
    utilizador_codigo varchar(20) NOT NULL REFERENCES utilizador(codigo),
    encerrado_em timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE TRIGGER recibo_pedido_encerrado_imutavel
    BEFORE UPDATE OR DELETE ON recibo_pedido_encerrado
    FOR EACH ROW EXECUTE FUNCTION recibo_pedido_idempotente_imutavel();
