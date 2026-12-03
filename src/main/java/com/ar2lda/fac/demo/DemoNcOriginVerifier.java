package com.ar2lda.fac.demo;

import com.ar2lda.fac.exception.ConflictException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Prova experimental para a origem de NC; não activa a emissão. */
@Component
@Profile("demo")
public class DemoNcOriginVerifier {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Environment env;

    public DemoNcOriginVerifier(JdbcTemplate db, ObjectMapper json, Environment env) {
        this.db=db; this.json=json; this.env=env;
    }

    /** O chamador deve bloquear primeiro o pendente, respeitando a ordem do legado. */
    @Transactional(propagation = Propagation.MANDATORY)
    public JsonNode verificar(long id, String numero) {
        try {
            var docs=db.queryForList("select id_tipo_documento,estado,anulado from documento_comercial where id=? for update",id);
            if (docs.size()!=1 || !"FT".equals(docs.getFirst().get("id_tipo_documento"))
                    || !"EMITIDO".equals(docs.getFirst().get("estado"))
                    || !Boolean.FALSE.equals(docs.getFirst().get("anulado")))
                throw new ConflictException("Factura de origem indisponível ou anulada");
            var proofs=db.queryForList("select * from demo_saft_signature_evidence where documento_id=? for share",id);
            if (proofs.size()!=1) throw new ConflictException("Falta a prova original da assinatura da factura");
            var rows=db.queryForList("select id,iva_calculado,iva_liquidado,fiscal_misencao_codigo,fiscal_fundamento,fiscal_tratamento_liquidacao from linha_documento_comercial where id_documento_comercial=? order by numero_linha,id for update",id);
            var evidence=new DemoSaftEvidence(db,json,env,java.util.Map.of(id,proofs.getFirst()));
            var signature=evidence.signature(id,numero);
            if (!evidence.matchesHistoricalKeyVersion(id,numero,signature.keyVersion())
                    || !evidence.verifiesHash(id,numero,signature)
                    || !evidence.isOwnNormalVatInvoice(id))
                throw new ConflictException("Assinatura ou enquadramento histórico da factura não comprovados");
            var signed=json.readTree((byte[])proofs.getFirst().get("signed_bytes"));
            var lines=signed.path("linhas");
            if (!lines.isArray() || rows.size()!=lines.size() || rows.isEmpty())
                throw new ConflictException("Linhas históricas da factura não comprovadas");
            for (int i=0;i<rows.size();i++) {
                var line=lines.get(i); var row=rows.get(i); var fiscal=line.path("resultadoFiscal");
                if (!same(line.path("id"),row.get("id")) || !fiscal.isObject()
                        || !same(fiscal.path("ivaCalculado"),row.get("iva_calculado"))
                        || !same(fiscal.path("ivaLiquidado"),row.get("iva_liquidado"))
                        || !same(fiscal.path("mIsencaoCodigo"),row.get("fiscal_misencao_codigo"))
                        || !same(fiscal.path("fundamentoFiscal"),row.get("fiscal_fundamento"))
                        || !same(fiscal.path("tratamentoLiquidacao"),row.get("fiscal_tratamento_liquidacao")))
                    throw new ConflictException("Dados fiscais da linha histórica não comprovados");
            }
            return signed;
        } catch (ConflictException error) { throw error; }
        catch (Exception error) { throw new ConflictException("Prova histórica da factura indisponível ou inválida"); }
    }

    private static boolean same(JsonNode node,Object value) {
        if (node.isMissingNode()) return false;
        if (node.isNull()) return value==null;
        if (value==null) return false;
        if (node.isNumber() && value instanceof Number)
            return node.decimalValue().compareTo(new BigDecimal(value.toString()))==0;
        return node.asText().equals(value.toString());
    }
}
