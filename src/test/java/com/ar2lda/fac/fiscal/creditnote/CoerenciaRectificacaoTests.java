package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CoerenciaRectificacaoTests {
    private static BigDecimal d(String valor) { return new BigDecimal(valor); }

    @Test void confirmaTaxaHistoricaSemConsultarTabelaActual() {
        assertDoesNotThrow(() -> CoerenciaRectificacao.validar(d("70.00"), d("23"), d("16.10"), "NORMAL", "NORMAL", null, null));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.00"), d("23"), d("16.11"), "NORMAL", "NORMAL", null, null));
    }

    @Test void exigeTaxaZeroMotivoEFundamentoParaIsencao() {
        assertDoesNotThrow(() -> CoerenciaRectificacao.validar(d("70.00"), d("0"), d("0"), "ISENTA", "NORMAL", "M07", "Fundamento"));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.00"), d("23"), d("0"), "ISENTA", "NORMAL", "M07", "Fundamento"));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.00"), d("0"), d("0"), "ISENTA", "NORMAL", "M07", ""));
    }

    @Test void naoAdmiteTratamentoNaoLiquidadoOuPrecisaoNaoValidada() {
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.00"), d("23"), d("0"), "NORMAL", "NAO_LIQUIDAR", "M10", "Fundamento"));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.005"), d("23"), d("16.10"), "NORMAL", "NORMAL", null, null));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("0"), d("23"), d("0"), "NORMAL", "NORMAL", null, null));
        assertThrows(IllegalArgumentException.class, () -> CoerenciaRectificacao.validar(d("70.00"), d("23"), d("16.10"), null, "NORMAL", null, null));
    }
}
