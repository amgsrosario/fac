package com.ar2lda.fac.service;

import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.model.Artigo;
import com.ar2lda.fac.model.DocumentoComercial;
import com.ar2lda.fac.model.TipoDocumento;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ArtigoInactivoVendaTests {
    private static TipoDocumento tipo(String codigo) {
        return new TipoDocumento(codigo, codigo, null, null, null, null, 2, 1, 1, false);
    }
    @Test void recusaArtigoInactivoEmVendaMasPermiteRectificacaoHistorica() {
        var artigo = new Artigo("TRINT");
        artigo.setInativo(true);
        var documento = new DocumentoComercial();
        documento.setTipoDocumento(tipo("FT"));
        assertThatThrownBy(() -> LinhaDocumentoComercialService.validarArtigoActivoParaVenda(artigo, documento))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("TRINT");
        documento.setTipoDocumento(tipo("NC"));
        assertThatCode(() -> LinhaDocumentoComercialService.validarArtigoActivoParaVenda(artigo, documento)).doesNotThrowAnyException();
        documento.setTipoDocumento(tipo("FT"));
        artigo.setInativo(false);
        assertThatCode(() -> LinhaDocumentoComercialService.validarArtigoActivoParaVenda(artigo, documento)).doesNotThrowAnyException();
    }
}
