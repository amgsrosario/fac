package com.ar2lda.fac.demo;

import com.ar2lda.fac.fiscal.saft.SaftFtExport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DemoSaftEvidenceTests {
    @Test void originVerificationRejectsAlteredHistoricalVatAndMissingProof() throws Exception {
        var mapper=new ObjectMapper(); var generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024); var pair=generator.generateKeyPair();
        var fiscal=new LinkedHashMap<String,Object>(); fiscal.put("ivaCalculado",new java.math.BigDecimal("23.00"));
        fiscal.put("ivaLiquidado",new java.math.BigDecimal("23.00")); fiscal.put("mIsencaoCodigo",null);
        fiscal.put("fundamentoFiscal",null); fiscal.put("tratamentoLiquidacao","NORMAL");
        var line=new LinkedHashMap<String,Object>(); line.put("id",5); line.put("tipoLinha","COMERCIAL"); line.put("artigoId","ART");
        line.put("resultadoFiscal",fiscal);
        var archived=Map.of("documento",Map.of("id",42,"numeroDocumentoCompleto","FT DEMO26/42","tipoDocumentoId","FT"),"linhas",List.of(line));
        byte[] signed=mapper.writeValueAsBytes(archived); var signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate()); signer.update(signed); byte[] signature=signer.sign();
        String hash=Base64.getEncoder().encodeToString(signature);
        var envelope=new LinkedHashMap<String,Object>(); envelope.put("scope","SYNTHETIC_ONLY"); envelope.put("documentId",42);
        envelope.put("documentNumber","FT DEMO26/42"); envelope.put("documentSignature",hash); envelope.put("keyVersion","1");
        envelope.put("manifestSha256","manifest-test"); envelope.put("provenance","OWN_BILLING"); envelope.put("vatRegime","NORMAL_NO_CASH_VAT");
        envelope.put("lineFacts",List.of(Map.of("id",5,"codigo","ART")));
        byte[] envelopeBytes=mapper.writeValueAsBytes(envelope); signer.initSign(pair.getPrivate()); signer.update(envelopeBytes);
        Map<String,Object> proof=new LinkedHashMap<>(); proof.put("key_version","1"); proof.put("numero_documento","FT DEMO26/42");
        proof.put("public_key",pair.getPublic().getEncoded()); proof.put("signature",signature); proof.put("signed_bytes",signed);
        proof.put("envelope",envelopeBytes); proof.put("envelope_signature",signer.sign());
        Map<String,Object> document=new LinkedHashMap<>(); document.put("id_tipo_documento","FT"); document.put("estado","EMITIDO");
        document.put("anulado",false); document.put("qr_payload","TUULI-DEMO-1\n"+mapper.writeValueAsString(Map.of("documentId",42,"signature",hash)));
        Map<String,Object> row=new LinkedHashMap<>(); row.put("id",5L); row.put("tipo_linha","COMERCIAL"); row.put("artigo_codigo","ART");
        row.put("iva_calculado",new java.math.BigDecimal("23.00")); row.put("iva_liquidado",new java.math.BigDecimal("23.00"));
        row.put("fiscal_tratamento_liquidacao","NORMAL");
        var db=mock(JdbcTemplate.class);
        when(db.queryForList(anyString(),eq(42L))).thenAnswer(call->{
            String sql=call.getArgument(0);
            if(sql.contains("demo_saft_signature_evidence")) return List.of(proof);
            if(sql.contains("linha_documento_comercial")) return List.of(row);
            return List.of(document);
        });
        when(db.queryForMap(anyString(),eq(42L))).thenReturn(document);
        var env=new MockEnvironment().withProperty("fac.demo.saft.public-key-sha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pair.getPublic().getEncoded())))
                .withProperty("fac.demo.saft.manifest-sha256","manifest-test");
        var verifier=new DemoNcOriginVerifier(db,mapper,env);
        assertThat(verifier.verificar(42,"FT DEMO26/42").path("linhas").size()).isEqualTo(1);
        row.put("iva_liquidado",new java.math.BigDecimal("22.99"));
        assertThatThrownBy(()->verifier.verificar(42,"FT DEMO26/42")).hasMessageContaining("Dados fiscais da linha histórica");
        document.put("anulado",true);
        assertThatThrownBy(()->verifier.verificar(42,"FT DEMO26/42")).hasMessageContaining("indisponível ou anulada");
        document.put("anulado",false);
        when(db.queryForList(contains("demo_saft_signature_evidence"),eq(42L))).thenReturn(List.of());
        assertThatThrownBy(()->verifier.verificar(42,"FT DEMO26/42")).hasMessageContaining("Falta a prova original");
    }
    @Test void signedNcReferenceRejectsNumberDateAndReasonTampering() throws Exception {
        var mapper=new ObjectMapper();
        var generator=KeyPairGenerator.getInstance("RSA"); generator.initialize(1024); var pair=generator.generateKeyPair();
        var ref=new LinkedHashMap<String,Object>(); ref.put("documentoId",17); ref.put("numero","FT DEMO26/7");
        ref.put("data","2026-11-27"); ref.put("motivo","Correcção de preço");
        var archived=new LinkedHashMap<String,Object>();
        archived.put("documento",Map.of("id",42,"numeroDocumentoCompleto","NC NC26/1","tipoDocumentoId","NC"));
        archived.put("linhas",List.of(Map.of("id",6,"tipoLinha","COMERCIAL","artigoId","ART")));
        archived.put("referenciaRectificacao",ref);
        archived.put("referenciasLinhas",List.of(Map.of("linhaNotaId",6,"linhaOrigemId",7,"numeroOrigem",1)));
        byte[] signed=mapper.writeValueAsBytes(archived);
        var signer=Signature.getInstance("SHA256withRSA"); signer.initSign(pair.getPrivate()); signer.update(signed);
        byte[] signature=signer.sign(); String hash=Base64.getEncoder().encodeToString(signature);
        var envelope=new LinkedHashMap<String,Object>();
        envelope.put("scope","SYNTHETIC_ONLY"); envelope.put("documentId",42); envelope.put("documentNumber","NC NC26/1");
        envelope.put("documentSignature",hash); envelope.put("keyVersion","1"); envelope.put("manifestSha256","manifest-test");
        envelope.put("lineFacts",List.of(Map.of("id",6,"codigo","ART")));
        byte[] envelopeBytes=mapper.writeValueAsBytes(envelope); signer.initSign(pair.getPrivate()); signer.update(envelopeBytes);
        Map<String,Object> proof=new LinkedHashMap<>(); proof.put("key_version","1"); proof.put("numero_documento","NC NC26/1");
        proof.put("public_key",pair.getPublic().getEncoded()); proof.put("signature",signature); proof.put("signed_bytes",signed);
        proof.put("envelope",envelopeBytes); proof.put("envelope_signature",signer.sign());
        Map<String,Object> row=new LinkedHashMap<>(); row.put("id_tipo_documento","NC");
        row.put("qr_payload","TUULI-DEMO-1\n"+mapper.writeValueAsString(Map.of("documentId",42,"signature",hash)));
        Map<String,Object> stored=new LinkedHashMap<>(); stored.put("documento_origem_id",17L); stored.put("numero_origem","FT DEMO26/7");
        stored.put("data_origem",java.sql.Date.valueOf("2026-11-27")); stored.put("motivo","Correcção de preço");
        Map<String,Object> binding=new LinkedHashMap<>(); binding.put("linha_nc_id",6L); binding.put("linha_origem_id",7L); binding.put("numero_origem",1);
        Map<String,Object> lineRow=new LinkedHashMap<>(); lineRow.put("id",6L); lineRow.put("tipo_linha","COMERCIAL"); lineRow.put("artigo_codigo","ART");
        var db=mock(JdbcTemplate.class);
        when(db.queryForList(anyString(),eq(42L))).thenAnswer(call -> {
            String sql=call.getArgument(0);
            if (sql.contains("demo_saft_signature_evidence")) return List.of(proof);
            if (sql.contains("nc_linha_origem_rascunho")) return List.of(binding);
            if (sql.contains("nc_referencia")) return List.of(stored);
            if (sql.contains("linha_documento_comercial")) return List.of(lineRow);
            return List.of();
        });
        when(db.queryForMap(anyString(),eq(42L))).thenReturn(row);
        var env=new MockEnvironment().withProperty("fac.demo.saft.public-key-sha256",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pair.getPublic().getEncoded())))
                .withProperty("fac.demo.saft.manifest-sha256","manifest-test");
        var evidence=new DemoSaftEvidence(db,mapper,env);
        var candidate=new SaftFtExport.Signature(hash,"1");
        assertThat(evidence.matchesHistoricalKeyVersion(42,"NC NC26/1","1")).isTrue();
        assertThat(evidence.verifiesHash(42,"NC NC26/1",candidate)).isTrue();
        var historical=new DemoNcReferenceVerifier(db,mapper,env);
        assertThat(historical.verificar(42,"NC NC26/1").numero()).isEqualTo("FT DEMO26/7");
        assertThat(historical.verificarDocumento(42,"NC NC26/1").linhas().getFirst().numeroOrigem()).isEqualTo(1);
        stored.put("numero_origem","FT OUTRA/1"); assertThat(evidence.verifiesHash(42,"NC NC26/1",candidate)).isFalse();
        assertThatThrownBy(()->historical.verificar(42,"NC NC26/1"))
                .isInstanceOf(com.ar2lda.fac.exception.ConflictException.class);
        stored.put("numero_origem","FT DEMO26/7"); stored.put("data_origem",java.sql.Date.valueOf("2026-11-28"));
        assertThat(evidence.verifiesHash(42,"NC NC26/1",candidate)).isFalse();
        stored.put("data_origem",java.sql.Date.valueOf("2026-11-27")); stored.put("motivo","Outro");
        assertThat(evidence.verifiesHash(42,"NC NC26/1",candidate)).isFalse();
        stored.put("motivo","Correcção de preço"); binding.put("linha_origem_id",8L);
        assertThat(evidence.verifiesHash(42,"NC NC26/1",candidate)).isFalse();
    }
    @Test void missingOriginalEvidenceReportsTheCause() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForList(anyString(),eq(42L))).thenReturn(List.of());
        var env=new MockEnvironment().withProperty("fac.demo.saft.public-key-sha256","pin")
                .withProperty("fac.demo.saft.manifest-sha256","manifest");
        var evidence=new DemoSaftEvidence(db,new ObjectMapper(),env);
        assertThatThrownBy(()->evidence.isOwnNormalVatInvoice(42L))
                .isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("falta a prova original da assinatura demo");
    }

    @Test void signedEnvelopeIsBoundToTheTrustedKeyDocumentAndManifest() throws Exception {
        var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(1024);var pair=generator.generateKeyPair();
        byte[] originalSignature={1,2,3};
        var env=new MockEnvironment().withProperty("fac.demo.saft.public-key-sha256",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pair.getPublic().getEncoded())))
                .withProperty("fac.demo.saft.manifest-sha256","manifest-test");
        var envelope=new LinkedHashMap<String,Object>();
        envelope.put("scope","SYNTHETIC_ONLY");envelope.put("documentId",42);envelope.put("documentNumber","FT DEMO26/42");
        envelope.put("documentSignature",Base64.getEncoder().encodeToString(originalSignature));envelope.put("keyVersion","1");
        envelope.put("manifestSha256","manifest-test");envelope.put("provenance","OWN_BILLING");envelope.put("vatRegime","NORMAL_NO_CASH_VAT");
        byte[] bytes=new ObjectMapper().writeValueAsBytes(envelope);
        var signer=Signature.getInstance("SHA256withRSA");signer.initSign(pair.getPrivate());signer.update(bytes);
        Map<String,Object> record=new LinkedHashMap<>();record.put("key_version","1");record.put("numero_documento","FT DEMO26/42");
        record.put("public_key",pair.getPublic().getEncoded());record.put("signature",originalSignature);
        record.put("envelope",bytes);record.put("envelope_signature",signer.sign());
        var db=mock(JdbcTemplate.class);when(db.queryForList(anyString(),eq(42L))).thenReturn(List.of(record));
        var evidence=new DemoSaftEvidence(db,new ObjectMapper(),env);
        assertThat(evidence.isOwnNormalVatInvoice(42L)).isTrue();
        byte[] altered=bytes.clone();altered[altered.length-2]^=1;record.put("envelope",altered);
        assertThatThrownBy(()->evidence.isOwnNormalVatInvoice(42L)).isInstanceOf(SaftFtExport.Refusal.class)
                .hasMessageContaining("Prova adicional demo inválida");
        record.put("envelope",bytes);env.setProperty("fac.demo.saft.manifest-sha256","other");
        var wrongManifest=new DemoSaftEvidence(db,new ObjectMapper(),env);
        assertThatThrownBy(()->wrongManifest.isOwnNormalVatInvoice(42L)).isInstanceOf(SaftFtExport.Refusal.class)
                .hasMessageContaining("Vínculo da prova demo divergente");
    }
}
