package com.ar2lda.fac.controller.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class DocumentoComercialImpressaoDtoTests {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Test void existingDocumentsKeepTheSameSignedFields() {
        var original = json.valueToTree(new DocumentoComercialImpressaoDto(null, null, List.of()));
        assertThat(original.has("empresa")).isTrue();
        assertThat(original.has("documento")).isTrue();
        assertThat(original.has("linhas")).isTrue();
        assertThat(original.has("referenciaRectificacao")).isFalse();
    }

    @Test void rectificationReferenceIsPartOfTheSerializableSnapshot() {
        var ref = new DocumentoComercialImpressaoDto.ReferenciaRectificacao(17,"FT DEMO26/7",LocalDate.of(2026,11,27),"Correcção de preço");
        var snapshot = json.valueToTree(new DocumentoComercialImpressaoDto(null, null, List.of(), ref));
        assertThat(snapshot.path("referenciaRectificacao").path("documentoId").asLong()).isEqualTo(17);
        assertThat(snapshot.path("referenciaRectificacao").path("numero").asText()).isEqualTo("FT DEMO26/7");
        assertThat(snapshot.path("referenciaRectificacao").path("data").asText()).isEqualTo("2026-11-27");
        assertThat(snapshot.path("referenciaRectificacao").path("motivo").asText()).isEqualTo("Correcção de preço");
    }

    @Test void ftAndFrWithoutReferenceKeepTheThreeFieldSignedBytes() throws Exception {
        for (String type : List.of("FT", "FRE")) {
            var doc = mock(DocumentoComercialDto.class);
            when(doc.tipoDocumentoId()).thenReturn(type);
            when(doc.serie()).thenReturn("FT".equals(type) ? "DEMO26" : "FR26");
            when(doc.numeroDocumento()).thenReturn(7L);
            var before = new java.util.LinkedHashMap<String,Object>();
            before.put("empresa",null); before.put("documento",doc); before.put("linhas",List.of());
            assertThat(json.writeValueAsBytes(new DocumentoComercialImpressaoDto(null,doc,List.of())))
                    .isEqualTo(json.writeValueAsBytes(before));
        }
    }
}
