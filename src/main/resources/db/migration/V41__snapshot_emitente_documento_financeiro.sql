-- Dados históricos não são inferidos; a identidade conservada não pode ser alterada.
ALTER TABLE documento_financeiro ADD COLUMN emitente_snapshot_json TEXT;
CREATE FUNCTION impedir_alteracao_emitente_financeiro() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.emitente_snapshot_json IS DISTINCT FROM OLD.emitente_snapshot_json THEN
        RAISE EXCEPTION 'Identidade histórica do emitente do documento financeiro é imutável';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER documento_financeiro_emitente_imutavel BEFORE UPDATE ON documento_financeiro
FOR EACH ROW EXECUTE FUNCTION impedir_alteracao_emitente_financeiro();
