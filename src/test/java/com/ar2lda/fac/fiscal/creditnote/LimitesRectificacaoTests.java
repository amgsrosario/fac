package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.ar2lda.fac.fiscal.creditnote.LimitesRectificacao.*;

class LimitesRectificacaoTests {
    private static Valores v(String q, String b, String i) { return new Valores(new BigDecimal(q),new BigDecimal(b),new BigDecimal(i)); }
    @Test void permiteRectificacoesParciaisAteAosValoresHistoricos() {
        assertDoesNotThrow(() -> validar(v("2","100","23"),v("1","50","11.50"),v("1","50","11.50")));
    }
    @Test void bloqueiaExcessoIndependenteEmQuantidadeBaseOuImposto() {
        var o=v("2","100","23"); var a=v("1","50","11.50");
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1.000001","50","11.50")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","50.01","11.50")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","50","11.51")));
    }
    @Test void preservaPrecisaoDoSnapshotEPermiteRectificacaoMonetaria() {
        assertDoesNotThrow(() -> validar(v("1","100.000001","23.000001"),v("0","0.000001","0.000001"),v("0","100","23")));
    }
    @Test void naoIgnoraFraccoesHistoricasAoConferirLimites() {
        assertThrows(IllegalArgumentException.class, () -> validar(v("1","100.000001","23"),v("0","0.000002","0"),v("0","100","23")));
    }
    @Test void rectificacaoIntegralDepoisDeParcialEmCentimosExactos() {
        var original=v("1","100.00","23.00");
        var parcial=v("0","30.00","6.90");
        validar(original,v("0","0","0"),parcial);
        assertDoesNotThrow(() -> validarIntegral(original,parcial,v("1","70.00","16.10")));
        assertDoesNotThrow(() -> validarIntegral(original,parcial,v("0","70.00","16.10")));
    }
    @Test void bloqueiaRectificacaoIntegralComResiduoSubcentimoSemRegraValidada() {
        var original=v("1","100.005000","23.001150");
        var parcial=v("0","30.00","6.90");
        validar(original,v("0","0","0"),parcial);
        assertThrows(IllegalArgumentException.class,
            () -> validar(original,parcial,v("1","70.005000","16.101150")));
        assertThrows(IllegalArgumentException.class,
            () -> validar(original,parcial,v("1","70.01","16.11")));
        assertDoesNotThrow(() -> validar(original,parcial,v("1","70.00","16.10")));
        assertThrows(IllegalArgumentException.class,
            () -> validarIntegral(original,parcial,v("1","70.00","16.10")));
    }
    @Test void permiteImpostoZeroEmLinhaIsenta() {
        assertDoesNotThrow(() -> validar(v("1","100","0"),v("0","0","0"),v("1","100","0")));
    }
    @Test void bloqueiaExcessoDeIvaCausadoPorArredondamentosParciais() {
        // 0,03 × 23% arredonda para 0,01, mas duas parcelas assim
        // ultrapassam o IVA original de 0,01 sobre a base de 0,06.
        assertThrows(IllegalArgumentException.class, () -> validar(v("1","0.06","0.01"),
                v("0","0.03","0.01"),v("1","0.03","0.01")));
    }
    @Test void rejeitaValoresVaziosNegativosEPrecisaoExcessiva() {
        var o=v("2","100","23"); var a=v("0","0","0");
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("0","0","0")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","-1","0")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","1.001","0")));
    }
}
