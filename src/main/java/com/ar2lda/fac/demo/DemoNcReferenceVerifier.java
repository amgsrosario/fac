package com.ar2lda.fac.demo;

import com.ar2lda.fac.controller.dto.DocumentoComercialImpressaoDto.ReferenciaRectificacao;
import com.ar2lda.fac.exception.ConflictException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Lê a referência da prova assinada; não aceita uma referência enviada pelo cliente. */
@Component
@Profile("demo")
public class DemoNcReferenceVerifier {
    public record Referencias(ReferenciaRectificacao documento,
                              java.util.List<com.ar2lda.fac.controller.dto.DocumentoComercialImpressaoDto.ReferenciaLinha> linhas) {
        public Referencias { linhas=java.util.List.copyOf(linhas); }
    }
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Environment env;

    public DemoNcReferenceVerifier(JdbcTemplate db, ObjectMapper json, Environment env) {
        this.db=db; this.json=json; this.env=env;
    }

    public ReferenciaRectificacao verificar(long id, String numero) {
        return verificarDocumento(id,numero).documento();
    }

    public Referencias verificarDocumento(long id, String numero) {
        try {
            var proofs=db.queryForList("select * from demo_saft_signature_evidence where documento_id=?",id);
            if (proofs.size()!=1) throw new ConflictException("Prova original da NC indisponível");
            var proof=proofs.getFirst();
            var evidence=new DemoSaftEvidence(db,json,env,java.util.Map.of(id,proof));
            var signature=evidence.signature(id,numero);
            if (!evidence.matchesHistoricalKeyVersion(id,numero,signature.keyVersion())
                    || !evidence.verifiesHash(id,numero,signature))
                throw new ConflictException("Assinatura ou referência histórica da NC não comprovada");
            byte[] signed=(byte[])proof.get("signed_bytes");
            var ref=json.readTree(signed).path("referenciaRectificacao");
            long original=ref.path("documentoId").asLong();
            String number=ref.path("numero").asText(), reason=ref.path("motivo").asText();
            LocalDate date=LocalDate.parse(ref.path("data").asText());
            if (original<=0 || number.isBlank() || reason.isBlank())
                throw new ConflictException("Referência histórica da NC incompleta");
            var linhas=new java.util.ArrayList<com.ar2lda.fac.controller.dto.DocumentoComercialImpressaoDto.ReferenciaLinha>();
            var signedLines=json.readTree(signed).path("referenciasLinhas");
            if (!signedLines.isArray() || signedLines.isEmpty()) throw new ConflictException("Referências históricas de linhas indisponíveis");
            for (var line:signedLines) {
                long noteLine=line.path("linhaNotaId").asLong(), sourceLine=line.path("linhaOrigemId").asLong();
                int sourceNumber=line.path("numeroOrigem").asInt();
                if (noteLine<=0 || sourceLine<=0 || sourceNumber<=0) throw new ConflictException("Referência histórica de linha incompleta");
                linhas.add(new com.ar2lda.fac.controller.dto.DocumentoComercialImpressaoDto.ReferenciaLinha(noteLine,sourceLine,sourceNumber));
            }
            return new Referencias(new ReferenciaRectificacao(original,number,date,reason),linhas);
        } catch (ConflictException error) { throw error; }
        catch (Exception error) { throw new ConflictException("Prova original da NC indisponível ou inválida"); }
    }
}
