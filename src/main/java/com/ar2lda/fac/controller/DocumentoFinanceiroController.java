package com.ar2lda.fac.controller;

import com.ar2lda.fac.controller.dto.DocumentoFinanceiroCreateDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroDiagnosticoDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroImpressaoDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroResumoDto;
import com.ar2lda.fac.service.DocumentoFinanceiroService;
import com.ar2lda.fac.service.DocumentoFinanceiroPdfService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.format.annotation.DateTimeFormat;

import java.net.URI;
import java.time.LocalDate;

@RestController
@RequestMapping("/documentos-financeiros")
@RequiredArgsConstructor
public class DocumentoFinanceiroController implements GenericController {

    private final DocumentoFinanceiroService service;
    private final DocumentoFinanceiroPdfService pdfService;

    @PostMapping
    public ResponseEntity<DocumentoFinanceiroDto> create(
            @org.springframework.web.bind.annotation.RequestHeader("Idempotency-Key") java.util.UUID requestId,
            @RequestBody @Valid DocumentoFinanceiroCreateDto dto) {
        DocumentoFinanceiroDto created = service.createIdempotent(requestId, dto);
        URI location = gerarHeaderLocation(created.id());
        return ResponseEntity.created(location).body(created);
    }

    @PostMapping("/pedidos/{requestId}/consultar")
    @PreAuthorize("@functionalAuthorization.has(T(com.ar2lda.fac.model.PermissaoFuncional).TESOURARIA_GERIR)")
    public DocumentoFinanceiroService.SituacaoPedido consultarPedido(@PathVariable java.util.UUID requestId,
            @RequestBody @Valid DocumentoFinanceiroCreateDto dto) {
        return service.consultarPedido(requestId,dto);
    }

    @GetMapping
    public Page<DocumentoFinanceiroDto> list(Pageable pageable) {
        return service.list(pageable);
    }

    @GetMapping("/resumos")
    public Page<DocumentoFinanceiroResumoDto> listResumos(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicial,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFinal,
            @RequestParam(defaultValue = "false") boolean mostrarAnulados,
            Pageable pageable
    ) {
        return service.listResumos(dataInicial, dataFinal, mostrarAnulados, pageable);
    }

    @GetMapping("/{id}")
    public DocumentoFinanceiroDto getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @GetMapping("/{id}/impressao")
    public DocumentoFinanceiroImpressaoDto getImpressao(@PathVariable Long id) {
        return service.getImpressao(id);
    }

    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("@functionalAuthorization.has(T(com.ar2lda.fac.model.PermissaoFuncional).DOCUMENTO_OBTER_PDF)")
    public ResponseEntity<byte[]> getPdf(@PathVariable Long id) {
        DocumentoFinanceiroPdfService.PdfDocumento pdf = pdfService.gerar(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + pdf.filename() + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf.content());
    }

    @GetMapping("/{id}/diagnostico")
    public DocumentoFinanceiroDiagnosticoDto getDiagnostico(@PathVariable Long id) {
        return service.getDiagnostico(id);
    }

    @GetMapping(value = "/{id}/diagnostico/html", produces = MediaType.TEXT_HTML_VALUE)
    public String getDiagnosticoHtml(@PathVariable Long id) {
        return service.getDiagnosticoHtml(id);
    }

    @PostMapping("/{id}/anular")
    public DocumentoFinanceiroDto anular(@PathVariable Long id) {
        return service.anular(id);
    }
}
