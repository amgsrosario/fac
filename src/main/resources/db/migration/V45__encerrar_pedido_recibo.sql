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
