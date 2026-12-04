package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RectificacaoHistoricaSeguraTests {
    private static BigDecimal d(String x) { return new BigDecimal(x); }
    private static LimitesRectificacao.Valores v(String q,String b,String i) {
        return new LimitesRectificacao.Valores(d(q),d(b),d(i));
    }
    private static void normal(LimitesRectificacao.Valores o,LimitesRectificacao.Valores a,
                               LimitesRectificacao.Valores p,boolean integral) {
        RectificacaoHistoricaSegura.validar(o,a,p,d("23"),"NORMAL","NORMAL",null,null,integral);
    }
    @Test void rectificaIntegralmenteAposParcialQuandoValoresReconciliam() {
        var o=v("1","100.00","23.00"); var a=v("0","30.00","6.90");
        assertDoesNotThrow(()->normal(o,a,v("0","70.00","16.10"),true));
    }
    @Test void recusaOrigemHistoricaComFraccaoDeCentimo() {
        assertThrows(IllegalArgumentException.class,()->normal(v("1","100.005000","23.001150"),
                v("0","0","0"),v("0","30.00","6.90"),false));
    }
    @Test void recusaDiferencaIvaAcumuladoMesmoSemUltrapassarOriginal() {
        assertThrows(IllegalArgumentException.class,()->normal(v("1","0.07","0.02"),
                v("0","0.03","0.01"),v("0","0.03","0.01"),false));
    }
    @Test void validaIsencaoSemInventarImposto() {
        assertDoesNotThrow(()->RectificacaoHistoricaSegura.validar(v("1","100","0"),v("0","30","0"),
                v("0","70","0"),d("0"),"ISENTA","NORMAL","M07","Fundamento",true));
        assertThrows(IllegalArgumentException.class,()->RectificacaoHistoricaSegura.validar(v("1","100","0"),v("0","30","0"),
                v("0","70","0"),d("0"),"ISENTA","NORMAL","M07","",true));
    }
}
