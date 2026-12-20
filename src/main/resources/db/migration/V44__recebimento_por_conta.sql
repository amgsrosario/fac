-- A aplicação posterior não constitui uma nova entrada de dinheiro.
CREATE TABLE recebimento_por_conta (
    documento_financeiro_id bigint PRIMARY KEY REFERENCES documento_financeiro(id),
    valor numeric(19,2) NOT NULL CHECK (valor > 0)
);
CREATE TABLE recebimento_por_conta_aplicacao (
    id uuid PRIMARY KEY,
    documento_financeiro_id bigint NOT NULL REFERENCES recebimento_por_conta(documento_financeiro_id),
    pendente_id bigint NOT NULL REFERENCES pendente(id),
    valor numeric(19,2) NOT NULL CHECK (valor > 0),
    valor_pendente_antes numeric(19,6) NOT NULL,
    novo_valor_pendente numeric(19,6) NOT NULL,
    utilizador_codigo varchar(20) NOT NULL REFERENCES utilizador(codigo),
    criado_em timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE FUNCTION recebimento_conta_imutavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Histórico de recebimento por conta é imutável';
END $$;
CREATE TRIGGER recebimento_conta_imutavel BEFORE UPDATE OR DELETE ON recebimento_por_conta
    FOR EACH ROW EXECUTE FUNCTION recebimento_conta_imutavel();
CREATE TRIGGER recebimento_conta_aplicacao_imutavel BEFORE UPDATE OR DELETE ON recebimento_por_conta_aplicacao
    FOR EACH ROW EXECUTE FUNCTION recebimento_conta_imutavel();
CREATE TRIGGER recebimento_conta_nao_truncar BEFORE TRUNCATE ON recebimento_por_conta
    FOR EACH STATEMENT EXECUTE FUNCTION recebimento_conta_imutavel();
CREATE TRIGGER recebimento_conta_aplicacao_nao_truncar BEFORE TRUNCATE ON recebimento_por_conta_aplicacao
    FOR EACH STATEMENT EXECUTE FUNCTION recebimento_conta_imutavel();

-- Mesmo ordenamento de bloqueios do circuito legado: pendente antes do recibo.
CREATE FUNCTION recebimento_conta_aplicacao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE alvo record; origem record; aplicado numeric;
BEGIN
    SELECT p.id_cliente,p.id_moeda,p.valor_pendente INTO alvo FROM pendente p
      JOIN documento_comercial d ON d.id=p.id_documento_comercial AND d.estado='EMITIDO' AND NOT d.anulado
      JOIN tipodocumento t ON t.id=d.id_tipo_documento AND t.codigo_fiscal='FT'
     WHERE p.id=NEW.pendente_id FOR UPDATE OF p;
    SELECT d.id_cliente,d.id_moeda,c.valor INTO origem FROM recebimento_por_conta c
      JOIN documento_financeiro d ON d.id=c.documento_financeiro_id AND NOT d.anulado
     WHERE c.documento_financeiro_id=NEW.documento_financeiro_id FOR UPDATE OF c, d;
    PERFORM 1 FROM documento_comercial d JOIN pendente p ON p.id_documento_comercial=d.id
      WHERE p.id=NEW.pendente_id AND d.estado='EMITIDO' AND NOT d.anulado FOR UPDATE OF d;
    IF NOT FOUND THEN RAISE EXCEPTION 'Factura de destino inactiva ou inexistente'; END IF;
    SELECT coalesce(sum(valor),0) INTO aplicado FROM recebimento_por_conta_aplicacao
     WHERE documento_financeiro_id=NEW.documento_financeiro_id;
    IF alvo.id_cliente IS NULL OR origem.id_cliente IS NULL
       OR alvo.id_cliente<>origem.id_cliente OR alvo.id_moeda<>origem.id_moeda
       OR NEW.valor>alvo.valor_pendente OR aplicado+NEW.valor>origem.valor
       OR NOT EXISTS (SELECT 1 FROM utilizador WHERE codigo=NEW.utilizador_codigo AND NOT inativo) THEN
        RAISE EXCEPTION 'Aplicação excede crédito ou pendente, ou pertence a outro cliente';
    END IF;
    NEW.valor_pendente_antes := alvo.valor_pendente;
    NEW.novo_valor_pendente := alvo.valor_pendente - NEW.valor;
    RETURN NEW;
END $$;
CREATE TRIGGER recebimento_conta_aplicacao_guard BEFORE INSERT ON recebimento_por_conta_aplicacao
    FOR EACH ROW EXECUTE FUNCTION recebimento_conta_aplicacao_guard();
CREATE FUNCTION recebimento_conta_aplicacao_saldo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE pendente SET valor_pendente=valor_pendente-NEW.valor WHERE id=NEW.pendente_id;
    RETURN NEW;
END $$;
CREATE TRIGGER recebimento_conta_aplicacao_saldo AFTER INSERT ON recebimento_por_conta_aplicacao
    FOR EACH ROW EXECUTE FUNCTION recebimento_conta_aplicacao_saldo();

-- Não anular um recebimento cujo crédito já foi utilizado sem um estorno próprio.
CREATE FUNCTION recebimento_conta_anulacao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT OLD.anulado AND NEW.anulado AND EXISTS (
        SELECT 1 FROM recebimento_por_conta_aplicacao WHERE documento_financeiro_id=OLD.id
    ) THEN RAISE EXCEPTION 'Recebimento por conta utilizado exige estorno próprio'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER recebimento_conta_anulacao_guard BEFORE UPDATE OF anulado ON documento_financeiro
    FOR EACH ROW EXECUTE FUNCTION recebimento_conta_anulacao_guard();

-- A parte por conta e as imputações iniciais devem somar exactamente o dinheiro do recibo.
CREATE FUNCTION recebimento_conta_emissao_commit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE pago numeric; imputado numeric;
BEGIN
    SELECT d.valor_pagamento_liquido INTO pago FROM documento_financeiro d
     JOIN tipodocumento t ON t.id=d.id_tipo_documento
     WHERE d.id=NEW.documento_financeiro_id AND NOT d.anulado AND t.codigo_fiscal='RC';
    SELECT coalesce(sum(l.valor_pagamento_liquido),0) INTO imputado
      FROM linha_documento_financeiro l WHERE l.id_documento_financeiro=NEW.documento_financeiro_id;
    IF pago IS NULL OR pago <> imputado + NEW.valor THEN
        RAISE EXCEPTION 'Dinheiro do recibo não reconcilia com imputações e valor por conta';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER recebimento_conta_emissao_commit AFTER INSERT ON recebimento_por_conta
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION recebimento_conta_emissao_commit();
