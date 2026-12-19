-- Preserva as aplicações históricas; as novas emissões disponibilizam crédito.
CREATE OR REPLACE FUNCTION nc_credito_integridade_commit() RETURNS trigger LANGUAGE plpgsql AS $$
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
    RETURN NULL;
END $$;
