package com.ar2lda.fac.controller.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.util.List;

public record DocumentoComercialImpressaoDto(
        EmitenteFiscalSnapshotDto empresa,
        DocumentoComercialDto documento,
        List<LinhaDocumentoComercialDto> linhas,
        @JsonInclude(JsonInclude.Include.NON_NULL) ReferenciaRectificacao referenciaRectificacao,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<ReferenciaLinha> referenciasLinhas
) {
    /** Preserve o formato de assinatura dos documentos que não são rectificativos. */
    public DocumentoComercialImpressaoDto(EmitenteFiscalSnapshotDto empresa, DocumentoComercialDto documento,
                                          List<LinhaDocumentoComercialDto> linhas) {
        this(empresa, documento, linhas, null, null);
    }

    public DocumentoComercialImpressaoDto(EmitenteFiscalSnapshotDto empresa, DocumentoComercialDto documento,
                                          List<LinhaDocumentoComercialDto> linhas, ReferenciaRectificacao referenciaRectificacao) {
        this(empresa, documento, linhas, referenciaRectificacao, null);
    }

    /** Valores congelados da factura original que devem integrar o conteúdo assinado da NC. */
    public record ReferenciaRectificacao(long documentoId, String numero,
                                         @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate data, String motivo) {}

    /** Relação entre linhas que deve integrar os bytes assinados da NC. */
    public record ReferenciaLinha(long linhaNotaId, long linhaOrigemId, int numeroOrigem) {}
}
