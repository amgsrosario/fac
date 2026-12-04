-- A V39 experimental existente só pode ser reutilizada quando todas as
-- colunas, restrições validadas, índices, funções e triggers activos forem
-- exactamente os da implementação revista. A ausência parcial, ou qualquer
-- divergência, bloqueia a migração sem modificar dados nem guardas.
DO $v40_migration$
DECLARE fingerprint text; object_count integer; existing_objects boolean;
BEGIN
    SELECT EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                    WHERE n.nspname='public' AND c.relname LIKE 'nc\_%' ESCAPE '\')
        OR EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
                    WHERE n.nspname='public' AND p.proname LIKE 'nc\_%' ESCAPE '\')
        OR EXISTS (SELECT 1 FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid
                    JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'
                    AND NOT t.tgisinternal AND t.tgname LIKE 'nc\_%' ESCAPE '\')
        INTO existing_objects;
    IF existing_objects THEN
WITH objects AS (
 SELECT 'col|'||c.relname||'|'||a.attnum||'|'||a.attname||'|'||format_type(a.atttypid,a.atttypmod)||'|'||a.attnotnull||'|'||coalesce(pg_get_expr(d.adbin,d.adrelid),'')||'|'||a.attidentity::text AS def
 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
 WHERE n.nspname='public' AND c.relkind='r' AND (c.relname LIKE 'nc\_%' ESCAPE '\' OR c.relname IN ('demo_saft_signature_evidence','demo_saft_receipt_evidence'))
 UNION ALL SELECT 'constraint|'||c.relname||'|'||x.conname||'|'||pg_get_constraintdef(x.oid,true)||'|'||x.convalidated FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND (c.relname LIKE 'nc\_%' ESCAPE '\' OR c.relname IN ('demo_saft_signature_evidence','demo_saft_receipt_evidence'))
 UNION ALL SELECT 'index|'||c.relname||'|'||i.relname||'|'||pg_get_indexdef(i.oid)||'|'||x.indisvalid||'|'||x.indisready FROM pg_index x JOIN pg_class c ON c.oid=x.indrelid JOIN pg_class i ON i.oid=x.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND (c.relname LIKE 'nc\_%' ESCAPE '\' OR c.relname IN ('demo_saft_signature_evidence','demo_saft_receipt_evidence'))
 UNION ALL SELECT 'function|'||p.proname||'|'||pg_get_functiondef(p.oid)||'|'||p.provolatile::text||'|'||p.prosecdef||'|'||coalesce(p.proconfig::text,'') FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND (p.proname LIKE 'nc\_%' ESCAPE '\' OR p.proname LIKE 'demo_saft_receipt\_%' ESCAPE '\' OR p.proname IN ('demo_saft_evidence_during_emission','demo_saft_evidence_at_commit','demo_saft_evidence_immutable'))
 UNION ALL SELECT 'trigger|'||c.relname||'|'||t.tgname||'|'||pg_get_triggerdef(t.oid,true)||'|'||t.tgenabled::text FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND NOT t.tgisinternal AND (t.tgname LIKE 'nc\_%' ESCAPE '\' OR (c.relname LIKE 'nc\_%' ESCAPE '\' OR c.relname IN ('demo_saft_signature_evidence','demo_saft_receipt_evidence')))
) SELECT md5(string_agg(def,E'\n' ORDER BY def)),count(*) INTO fingerprint, object_count FROM objects;

        IF object_count <> 157 OR fingerprint <> '345e466cc3d28418a72373c451691e5a' THEN
            RAISE EXCEPTION 'V40: esquema experimental de notas de crédito incompatível ou incompleto (objectos %, assinatura %); actualização interrompida', object_count, fingerprint;
        END IF;
        RAISE NOTICE 'V40: esquema experimental confirmado; dados e guardas preservados';
    ELSE
        EXECUTE $v40_schema$
CREATE TABLE nc_referencia (
    documento_nc_id bigint PRIMARY KEY REFERENCES documento_comercial(id),
    documento_origem_id bigint NOT NULL REFERENCES documento_comercial(id),
    numero_origem varchar(80) NOT NULL,
    data_origem date NOT NULL,
    motivo varchar(500) NOT NULL CHECK (length(trim(motivo)) > 0),
    CHECK (documento_nc_id <> documento_origem_id)
);

CREATE FUNCTION nc_referencia_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE nota bigint;
BEGIN
    nota := CASE WHEN TG_OP = 'DELETE' THEN OLD.documento_nc_id ELSE NEW.documento_nc_id END;
    IF TG_OP = 'UPDATE' AND NEW.documento_nc_id <> OLD.documento_nc_id THEN
        RAISE EXCEPTION 'A identidade da NC não pode ser alterada';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM documento_comercial WHERE id = nota AND estado = 'RASCUNHO' FOR UPDATE) THEN
        RAISE EXCEPTION 'Referência apenas pode ser alterada enquanto a NC é rascunho';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.documento_origem_id <> OLD.documento_origem_id
       AND EXISTS (SELECT 1 FROM nc_linha_origem_rascunho WHERE documento_nc_id=nota) THEN
        RAISE EXCEPTION 'Remova os vínculos de linhas antes de trocar a factura de origem';
    END IF;
    IF TG_OP <> 'DELETE' AND NOT EXISTS (
        SELECT 1 FROM documento_comercial n JOIN documento_comercial o ON o.id=NEW.documento_origem_id
         WHERE n.id=nota AND n.id_tipo_documento='NC' AND o.id_tipo_documento='FT'
           AND o.estado='EMITIDO' AND NOT o.anulado AND n.id_cliente=o.id_cliente
           AND n.id_moeda='EUR' AND n.id_moeda=o.id_moeda
           AND o.numero_documento_completo=NEW.numero_origem AND o.data_emissao=NEW.data_origem
           AND length(trim(NEW.numero_origem))>0
         FOR SHARE OF o
    ) THEN
        RAISE EXCEPTION 'Referência NC/FT não corresponde a factura activa do mesmo cliente e moeda';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END $$;
CREATE TRIGGER nc_referencia_guard BEFORE INSERT OR UPDATE OR DELETE ON nc_referencia
    FOR EACH ROW EXECUTE FUNCTION nc_referencia_guard();

-- Draft-only provenance; the emission transaction must validate signed fiscal
-- facts, limits and amounts before copying these bindings to the ledger.
CREATE TABLE nc_linha_origem_rascunho (
    documento_nc_id bigint NOT NULL REFERENCES nc_referencia(documento_nc_id),
    linha_nc_id bigint PRIMARY KEY REFERENCES linha_documento_comercial(id),
    linha_origem_id bigint NOT NULL REFERENCES linha_documento_comercial(id),
    CHECK (linha_nc_id <> linha_origem_id)
);
CREATE FUNCTION nc_linha_origem_rascunho_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE nota bigint;
BEGIN
    nota := CASE WHEN TG_OP='DELETE' THEN OLD.documento_nc_id ELSE NEW.documento_nc_id END;
    IF TG_OP='UPDATE' AND NEW.documento_nc_id <> OLD.documento_nc_id THEN
        RAISE EXCEPTION 'A identidade da NC não pode ser alterada';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM documento_comercial WHERE id=nota AND id_tipo_documento='NC'
                   AND estado='RASCUNHO' FOR UPDATE) THEN
        RAISE EXCEPTION 'Vínculo de linha apenas pode ser alterado enquanto a NC é rascunho';
    END IF;
    IF TG_OP <> 'DELETE' AND NOT EXISTS (
        SELECT 1 FROM nc_referencia r
        JOIN linha_documento_comercial n ON n.id=NEW.linha_nc_id AND n.id_documento_comercial=r.documento_nc_id
        JOIN linha_documento_comercial o ON o.id=NEW.linha_origem_id AND o.id_documento_comercial=r.documento_origem_id
        WHERE r.documento_nc_id=nota AND n.tipo_linha='COMERCIAL' AND o.tipo_linha='COMERCIAL'
        FOR SHARE OF n,o
    ) THEN RAISE EXCEPTION 'Linha da NC ou linha da factura de origem inválida'; END IF;
    RETURN CASE WHEN TG_OP='DELETE' THEN OLD ELSE NEW END;
END $$;
CREATE TRIGGER nc_linha_origem_rascunho_guard BEFORE INSERT OR UPDATE OR DELETE ON nc_linha_origem_rascunho
    FOR EACH ROW EXECUTE FUNCTION nc_linha_origem_rascunho_guard();

-- Recheck under lock: the invoice may have changed after the draft was saved.
CREATE FUNCTION nc_origem_emissao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id_tipo_documento='NC' AND NEW.serie='NC26'
       AND OLD.estado='RASCUNHO' AND NEW.estado='EMITIDO' THEN
        IF NOT EXISTS (
            SELECT 1 FROM nc_referencia r JOIN documento_comercial o ON o.id=r.documento_origem_id
             WHERE r.documento_nc_id=NEW.id AND o.id_tipo_documento='FT'
               AND o.estado='EMITIDO' AND NOT o.anulado AND o.id_cliente=NEW.id_cliente
               AND o.id_moeda='EUR' AND o.id_moeda=NEW.id_moeda
               AND o.numero_documento_completo=r.numero_origem AND o.data_emissao=r.data_origem
             FOR UPDATE OF o
        ) THEN RAISE EXCEPTION 'Emissão da NC recusada: factura de origem indisponível ou alterada'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_origem_emissao_guard BEFORE UPDATE ON documento_comercial
    FOR EACH ROW EXECUTE FUNCTION nc_origem_emissao_guard();

-- No reversal of the dependency is implemented yet. Fail closed instead of
-- permitting an invoice to be cancelled while an active NC refers to it.
CREATE FUNCTION nc_factura_anulacao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.id_tipo_documento='FT' AND OLD.estado='EMITIDO' AND NOT OLD.anulado
       AND (NEW.estado<>'EMITIDO' OR NEW.anulado) AND EXISTS (
           SELECT 1 FROM nc_referencia r JOIN documento_comercial n ON n.id=r.documento_nc_id
           WHERE r.documento_origem_id=OLD.id AND n.id_tipo_documento='NC'
             AND n.estado='EMITIDO' AND NOT n.anulado
       ) THEN
        RAISE EXCEPTION 'Factura com nota de crédito activa não pode ser anulada';
    END IF;
    IF OLD.id_tipo_documento='FT' AND OLD.estado='EMITIDO' AND NOT OLD.anulado
       AND (NEW.estado<>'EMITIDO' OR NEW.anulado) AND EXISTS (
           SELECT 1 FROM pendente p JOIN nc_compensacao c ON c.pendente_id=p.id
           WHERE p.id_documento_comercial=OLD.id
       ) THEN
        RAISE EXCEPTION 'Factura com compensação de crédito não pode ser anulada sem estorno';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_factura_anulacao_guard BEFORE UPDATE ON documento_comercial
    FOR EACH ROW EXECUTE FUNCTION nc_factura_anulacao_guard();

CREATE TABLE nc_credito (
    documento_nc_id bigint PRIMARY KEY REFERENCES documento_comercial(id),
    documento_origem_id bigint NOT NULL REFERENCES documento_comercial(id),
    cliente_id bigint NOT NULL REFERENCES cliente(id),
    moeda_id varchar(3) NOT NULL REFERENCES moeda(id),
    valor numeric(19,2) NOT NULL CHECK (valor > 0),
    CHECK (documento_nc_id <> documento_origem_id)
);

-- Credit reversal is not implemented. Do not silently detach a credit from
-- the documentary act that created it, even when no compensation exists yet.
CREATE FUNCTION nc_credito_anulacao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.id_tipo_documento='NC' AND OLD.estado='EMITIDO' AND NOT OLD.anulado
       AND (NEW.estado<>'EMITIDO' OR NEW.anulado)
       AND EXISTS (SELECT 1 FROM nc_credito WHERE documento_nc_id=OLD.id) THEN
        RAISE EXCEPTION 'NC com crédito registado exige estorno próprio antes da anulação';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_credito_anulacao_guard BEFORE UPDATE ON documento_comercial
    FOR EACH ROW EXECUTE FUNCTION nc_credito_anulacao_guard();

-- Part of the NC may reduce its source invoice; only the remainder is
-- available for a later explicit application to another pending invoice.
CREATE TABLE nc_aplicacao_origem (
    documento_nc_id bigint PRIMARY KEY REFERENCES nc_credito(documento_nc_id),
    pendente_id bigint NOT NULL REFERENCES pendente(id),
    valor numeric(19,2) NOT NULL CHECK (valor > 0),
    valor_antes numeric(19,2) NOT NULL CHECK (valor_antes >= 0),
    valor_depois numeric(19,2) NOT NULL CHECK (valor_depois >= 0),
    CHECK (valor_antes - valor = valor_depois)
);
CREATE FUNCTION nc_aplicacao_origem_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE pend record; credito record;
BEGIN
    SELECT id_documento_comercial,id_cliente,id_moeda,valor_pendente INTO pend
      FROM pendente WHERE id=NEW.pendente_id FOR UPDATE;
    SELECT documento_origem_id,cliente_id,moeda_id,valor INTO credito
      FROM nc_credito WHERE documento_nc_id=NEW.documento_nc_id FOR UPDATE;
    IF pend.id_documento_comercial IS NULL OR credito.documento_origem_id IS NULL
       OR pend.id_documento_comercial<>credito.documento_origem_id
       OR pend.id_cliente<>credito.cliente_id OR pend.id_moeda<>credito.moeda_id
       OR pend.valor_pendente<>NEW.valor_antes OR NEW.valor>credito.valor
       OR EXISTS (SELECT 1 FROM nc_compensacao WHERE documento_nc_id=NEW.documento_nc_id) THEN
        RAISE EXCEPTION 'Aplicação à factura de origem não corresponde ao crédito e ao saldo';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_aplicacao_origem_guard BEFORE INSERT ON nc_aplicacao_origem
    FOR EACH ROW EXECUTE FUNCTION nc_aplicacao_origem_guard();

CREATE FUNCTION nc_aplicacao_origem_actualizar_saldo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE pendente SET valor_pendente=NEW.valor_depois WHERE id=NEW.pendente_id;
    RETURN NULL;
END $$;
CREATE TRIGGER nc_aplicacao_origem_actualizar_saldo AFTER INSERT ON nc_aplicacao_origem
    FOR EACH ROW EXECUTE FUNCTION nc_aplicacao_origem_actualizar_saldo();

CREATE FUNCTION nc_aplicacao_origem_conferir_saldo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pendente WHERE id=NEW.pendente_id AND valor_pendente=NEW.valor_depois) THEN
        RAISE EXCEPTION 'Aplicação à origem não actualizou o saldo na mesma transacção';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER nc_aplicacao_origem_conferir_saldo
    AFTER INSERT ON nc_aplicacao_origem DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION nc_aplicacao_origem_conferir_saldo();

CREATE TABLE nc_compensacao (
    id uuid PRIMARY KEY,
    documento_nc_id bigint NOT NULL REFERENCES nc_credito(documento_nc_id),
    pendente_id bigint NOT NULL REFERENCES pendente(id),
    valor numeric(19,2) NOT NULL CHECK (valor > 0),
    utilizador_codigo varchar(20) NOT NULL REFERENCES utilizador(codigo),
    criado_em timestamptz NOT NULL DEFAULT current_timestamp
);

-- Resultado terminal de uma recusa de domínio, serializada pelo mesmo UUID da compensação.
CREATE TABLE nc_compensacao_recusa (
    id uuid PRIMARY KEY,
    documento_nc_id bigint NOT NULL,
    pendente_id bigint NOT NULL,
    valor numeric NOT NULL,
    utilizador_codigo varchar(20) NOT NULL,
    motivo text NOT NULL,
    criado_em timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE FUNCTION nc_compensacao_resultado_unico() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended('NC_COMPENSACAO:' || NEW.id::text,0));
    IF TG_TABLE_NAME = 'nc_compensacao' AND EXISTS (SELECT 1 FROM nc_compensacao_recusa WHERE id=NEW.id)
       OR TG_TABLE_NAME = 'nc_compensacao_recusa' AND EXISTS (SELECT 1 FROM nc_compensacao WHERE id=NEW.id) THEN
        RAISE EXCEPTION 'Já existe resultado terminal para este pedido';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_compensacao_resultado_unico BEFORE INSERT ON nc_compensacao
    FOR EACH ROW EXECUTE FUNCTION nc_compensacao_resultado_unico();
CREATE TRIGGER nc_compensacao_recusa_resultado_unico BEFORE INSERT ON nc_compensacao_recusa
    FOR EACH ROW EXECUTE FUNCTION nc_compensacao_resultado_unico();

CREATE FUNCTION nc_compensacao_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE pend record; credito record; utilizado numeric;
BEGIN
    SELECT p.id_cliente,p.id_moeda,p.valor_pendente INTO pend FROM pendente p
      JOIN documento_comercial d ON d.id=p.id_documento_comercial AND d.estado='EMITIDO' AND NOT d.anulado
     WHERE p.id=NEW.pendente_id FOR UPDATE OF p;
    SELECT c.cliente_id,c.moeda_id,c.valor INTO credito FROM nc_credito c
      JOIN documento_comercial n ON n.id=c.documento_nc_id AND n.id_tipo_documento='NC'
       AND n.estado='EMITIDO' AND NOT n.anulado
     WHERE c.documento_nc_id=NEW.documento_nc_id FOR UPDATE OF c;
    PERFORM 1 FROM documento_comercial WHERE id=NEW.documento_nc_id AND id_tipo_documento='NC'
       AND estado='EMITIDO' AND NOT anulado FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'NC inactiva ou inexistente'; END IF;
    PERFORM 1 FROM documento_comercial WHERE id=(SELECT id_documento_comercial FROM pendente WHERE id=NEW.pendente_id)
       AND estado='EMITIDO' AND NOT anulado FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Factura de destino inactiva ou inexistente'; END IF;
    SELECT coalesce((SELECT sum(valor) FROM nc_aplicacao_origem WHERE documento_nc_id=NEW.documento_nc_id),0)
         + coalesce((SELECT sum(valor) FROM nc_compensacao WHERE documento_nc_id=NEW.documento_nc_id),0) INTO utilizado;
    IF NOT EXISTS (SELECT 1 FROM utilizador WHERE codigo=NEW.utilizador_codigo AND NOT inativo)
       OR pend.id_cliente IS NULL OR credito.cliente_id IS NULL OR pend.id_cliente<>credito.cliente_id
       OR pend.id_moeda<>credito.moeda_id OR NEW.valor>pend.valor_pendente
       OR utilizado+NEW.valor>credito.valor THEN
        RAISE EXCEPTION 'Compensação excede crédito ou pendente, ou pertence a outro cliente';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_compensacao_guard BEFORE INSERT ON nc_compensacao
    FOR EACH ROW EXECUTE FUNCTION nc_compensacao_guard();
CREATE FUNCTION nc_compensacao_actualizar_saldo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE pendente SET valor_pendente=valor_pendente-NEW.valor WHERE id=NEW.pendente_id;
    RETURN NULL;
END $$;
CREATE TRIGGER nc_compensacao_actualizar_saldo AFTER INSERT ON nc_compensacao
    FOR EACH ROW EXECUTE FUNCTION nc_compensacao_actualizar_saldo();

-- Associates each rectified amount with its immutable original line.
CREATE TABLE nc_rectificacao_linha (
    documento_nc_id bigint NOT NULL REFERENCES nc_credito(documento_nc_id),
    linha_nc_id bigint NOT NULL REFERENCES linha_documento_comercial(id),
    linha_origem_id bigint NOT NULL REFERENCES linha_documento_comercial(id),
    quantidade numeric(19,6) NOT NULL CHECK (quantidade >= 0),
    base numeric(19,2) NOT NULL CHECK (base >= 0),
    iva numeric(19,2) NOT NULL CHECK (iva >= 0),
    PRIMARY KEY (linha_nc_id, linha_origem_id),
    CHECK (quantidade > 0 OR base > 0 OR iva > 0)
);
CREATE UNIQUE INDEX nc_rectificacao_uma_por_linha ON nc_rectificacao_linha(linha_nc_id);
CREATE INDEX nc_rectificacao_origem_idx ON nc_rectificacao_linha(linha_origem_id);

-- Additional database invariant; signature and fiscal provenance must still
-- be verified by the emission transaction, not inferred from these columns.
CREATE FUNCTION nc_rectificacao_linha_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE fonte record; anteriores record;
BEGIN
    SELECT o.quantidade AS quantidade_origem,o.base_tributavel AS base_origem,
           o.valor_imposto AS iva_origem,o.percentagem_iva AS taxa_origem,
           o.artigo_codigo AS artigo_origem,o.tipo_taxa_iva_codigo AS categoria_origem,
           n.base_tributavel AS base_nota,
           n.valor_imposto AS iva_nota,n.percentagem_iva AS taxa_nota,
           n.artigo_codigo AS artigo_nota,n.tipo_taxa_iva_codigo AS categoria_nota
      INTO fonte
      FROM nc_linha_origem_rascunho b
      JOIN nc_referencia r ON r.documento_nc_id=b.documento_nc_id
      JOIN nc_credito c ON c.documento_nc_id=b.documento_nc_id AND c.documento_origem_id=r.documento_origem_id
      JOIN documento_comercial d ON d.id=b.documento_nc_id AND d.id_tipo_documento='NC' AND d.estado='EMITIDO' AND NOT d.anulado
      JOIN documento_comercial f ON f.id=r.documento_origem_id AND f.id_tipo_documento='FT' AND f.estado='EMITIDO' AND NOT f.anulado
      JOIN linha_documento_comercial n ON n.id=b.linha_nc_id AND n.id_documento_comercial=d.id
      JOIN linha_documento_comercial o ON o.id=b.linha_origem_id AND o.id_documento_comercial=f.id
     WHERE b.documento_nc_id=NEW.documento_nc_id AND b.linha_nc_id=NEW.linha_nc_id
       AND b.linha_origem_id=NEW.linha_origem_id AND n.tipo_linha='COMERCIAL' AND o.tipo_linha='COMERCIAL'
     FOR UPDATE OF o;
    IF NOT FOUND THEN RAISE EXCEPTION 'Vínculo histórico de linha não comprovado'; END IF;
    IF fonte.quantidade_origem IS NULL OR fonte.base_origem IS NULL OR fonte.iva_origem IS NULL
       OR fonte.taxa_origem IS NULL OR fonte.artigo_origem IS NULL OR fonte.categoria_origem IS NULL
       OR fonte.artigo_nota IS DISTINCT FROM fonte.artigo_origem
       OR fonte.categoria_nota IS DISTINCT FROM fonte.categoria_origem
       OR fonte.taxa_nota IS DISTINCT FROM fonte.taxa_origem
       OR fonte.base_nota IS DISTINCT FROM NEW.base OR fonte.iva_nota IS DISTINCT FROM NEW.iva
       OR fonte.base_origem<>round(fonte.base_origem,2) OR fonte.iva_origem<>round(fonte.iva_origem,2)
       OR fonte.iva_origem<>round(fonte.base_origem*fonte.taxa_origem/100,2)
       OR NEW.iva<>round(NEW.base*fonte.taxa_origem/100,2) THEN
        RAISE EXCEPTION 'Dados ou montantes históricos da linha não reconciliam';
    END IF;
    SELECT coalesce(sum(quantidade),0) AS quantidade,coalesce(sum(base),0) AS base,coalesce(sum(iva),0) AS iva
      INTO anteriores FROM nc_rectificacao_linha WHERE linha_origem_id=NEW.linha_origem_id;
    IF anteriores.quantidade+NEW.quantidade>fonte.quantidade_origem
       OR anteriores.base+NEW.base>fonte.base_origem OR anteriores.iva+NEW.iva>fonte.iva_origem
       OR anteriores.iva+NEW.iva<>round((anteriores.base+NEW.base)*fonte.taxa_origem/100,2) THEN
        RAISE EXCEPTION 'Rectificação excede os limites ou tem IVA acumulado divergente';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_rectificacao_linha_guard BEFORE INSERT ON nc_rectificacao_linha
    FOR EACH ROW EXECUTE FUNCTION nc_rectificacao_linha_guard();
CREATE INDEX nc_compensacao_credito_idx ON nc_compensacao(documento_nc_id);
CREATE INDEX nc_compensacao_pendente_idx ON nc_compensacao(pendente_id);

CREATE FUNCTION nc_registo_imutavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Os registos de crédito e compensação são imutáveis';
END $$;
CREATE TRIGGER nc_credito_imutavel BEFORE UPDATE OR DELETE ON nc_credito
    FOR EACH ROW EXECUTE FUNCTION nc_registo_imutavel();
CREATE TRIGGER nc_aplicacao_origem_imutavel BEFORE UPDATE OR DELETE ON nc_aplicacao_origem
    FOR EACH ROW EXECUTE FUNCTION nc_registo_imutavel();
CREATE TRIGGER nc_compensacao_imutavel BEFORE UPDATE OR DELETE ON nc_compensacao
    FOR EACH ROW EXECUTE FUNCTION nc_registo_imutavel();
CREATE TRIGGER nc_compensacao_recusa_imutavel BEFORE UPDATE OR DELETE ON nc_compensacao_recusa
    FOR EACH ROW EXECUTE FUNCTION nc_registo_imutavel();
CREATE TRIGGER nc_rectificacao_imutavel BEFORE UPDATE OR DELETE ON nc_rectificacao_linha
    FOR EACH ROW EXECUTE FUNCTION nc_registo_imutavel();

-- Preserve the existing FT/FR rules; a demo NC additionally requires a
-- source invoice and a binding for every commercial line before archiving.
CREATE OR REPLACE FUNCTION demo_saft_evidence_during_emission() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM documento_comercial d
         WHERE d.id=NEW.documento_id AND d.estado='RASCUNHO'
           AND d.numero_documento_completo=NEW.numero_documento
           AND d.numero_documento IS NOT NULL AND d.qr_payload IS NULL
           AND ((d.id_tipo_documento='FT' AND d.serie='DEMO26')
             OR (d.id_tipo_documento='FRE' AND d.serie='FR26')
             OR (d.id_tipo_documento='NC' AND d.serie='NC26'
                 AND EXISTS (SELECT 1 FROM nc_referencia r WHERE r.documento_nc_id=d.id)
                 AND EXISTS (SELECT 1 FROM linha_documento_comercial l WHERE l.id_documento_comercial=d.id AND l.tipo_linha='COMERCIAL')
                 AND NOT EXISTS (SELECT 1 FROM linha_documento_comercial l
                                 WHERE l.id_documento_comercial=d.id AND l.tipo_linha='COMERCIAL'
                                   AND NOT EXISTS (SELECT 1 FROM nc_linha_origem_rascunho b
                                                   WHERE b.documento_nc_id=d.id AND b.linha_nc_id=l.id))))
    ) THEN RAISE EXCEPTION 'Demonstration evidence requires a numbered draft with complete origin references'; END IF;
    RETURN NEW;
END $$;

-- At commit a credit must be backed by the issued NC, its archived evidence,
-- all commercial lines and the reduction of the original outstanding debt.
-- This does not replace cryptographic and fiscal validation by the caller.
CREATE FUNCTION nc_credito_integridade_commit() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE total_linhas numeric; restante numeric; aplicado numeric;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM documento_comercial n JOIN nc_referencia r ON r.documento_nc_id=n.id
          JOIN documento_comercial f ON f.id=r.documento_origem_id
          JOIN demo_saft_signature_evidence e ON e.documento_id=n.id AND e.numero_documento=n.numero_documento_completo
         WHERE n.id=NEW.documento_nc_id AND n.id_tipo_documento='NC' AND n.estado='EMITIDO' AND NOT n.anulado
           AND f.id=NEW.documento_origem_id AND f.id_tipo_documento='FT' AND f.estado='EMITIDO' AND NOT f.anulado
           AND n.id_cliente=NEW.cliente_id AND f.id_cliente=NEW.cliente_id
           AND n.id_moeda=NEW.moeda_id AND f.id_moeda=NEW.moeda_id AND NEW.moeda_id='EUR'
           AND n.valor_total=NEW.valor
    ) THEN RAISE EXCEPTION 'NC emitida, assinatura ou crédito não reconciliam'; END IF;
    IF EXISTS (SELECT 1 FROM linha_documento_comercial l
                WHERE l.id_documento_comercial=NEW.documento_nc_id AND l.tipo_linha='COMERCIAL'
                  AND NOT EXISTS (SELECT 1 FROM nc_rectificacao_linha x WHERE x.documento_nc_id=NEW.documento_nc_id AND x.linha_nc_id=l.id))
       OR NOT EXISTS (SELECT 1 FROM nc_rectificacao_linha WHERE documento_nc_id=NEW.documento_nc_id) THEN
        RAISE EXCEPTION 'NC sem prova de todas as linhas rectificadas';
    END IF;
    SELECT coalesce(sum(base+iva),0) INTO total_linhas FROM nc_rectificacao_linha WHERE documento_nc_id=NEW.documento_nc_id;
    IF total_linhas<>NEW.valor THEN RAISE EXCEPTION 'Total do crédito difere das linhas da NC'; END IF;
    SELECT valor_pendente INTO restante FROM pendente WHERE id_documento_comercial=NEW.documento_origem_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'Pendente da factura de origem indisponível'; END IF;
    SELECT coalesce(sum(valor),0) INTO aplicado FROM nc_aplicacao_origem WHERE documento_nc_id=NEW.documento_nc_id;
    IF aplicado<>least(NEW.valor,restante+aplicado) THEN
        RAISE EXCEPTION 'Redução da factura de origem não corresponde ao crédito emitido';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER nc_credito_integridade_commit AFTER INSERT ON nc_credito
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION nc_credito_integridade_commit();

CREATE FUNCTION nc_emissao_credito_commit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id_tipo_documento='NC' AND NEW.serie='NC26' AND NEW.estado='EMITIDO'
       AND NOT EXISTS (SELECT 1 FROM nc_credito WHERE documento_nc_id=NEW.id) THEN
        RAISE EXCEPTION 'NC emitida sem registo financeiro correspondente';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER nc_emissao_credito_commit AFTER INSERT OR UPDATE ON documento_comercial
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION nc_emissao_credito_commit();

-- Preserve the supported print marker while blocking changes to fiscal data
-- and cancellation until an audited reversal exists. The JPA emission and
-- printing pipelines must be tested before this experimental guard is used.
CREATE FUNCTION nc_emitida_imutavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.id_tipo_documento='NC' AND OLD.serie='NC26' AND OLD.estado='EMITIDO'
       AND ((to_jsonb(NEW) - 'impresso') IS DISTINCT FROM (to_jsonb(OLD) - 'impresso')
            OR (OLD.impresso AND NOT NEW.impresso)) THEN
        RAISE EXCEPTION 'NC emitida não pode ser alterada sem procedimento de estorno';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nc_emitida_imutavel BEFORE UPDATE ON documento_comercial
    FOR EACH ROW EXECUTE FUNCTION nc_emitida_imutavel();

$v40_schema$;
    END IF;
END $v40_migration$;
