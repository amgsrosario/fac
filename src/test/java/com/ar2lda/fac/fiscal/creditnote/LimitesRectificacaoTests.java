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
    @Test void permiteImpostoZeroEmLinhaIsenta() {
        assertDoesNotThrow(() -> validar(v("1","100","0"),v("0","0","0"),v("1","100","0")));
    }
    @Test void rejeitaValoresVaziosNegativosEPrecisaoExcessiva() {
        var o=v("2","100","23"); var a=v("0","0","0");
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("0","0","0")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","-1","0")));
        assertThrows(IllegalArgumentException.class, () -> validar(o,a,v("1","1.001","0")));
    }
}
