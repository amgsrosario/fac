package com.ar2lda.fac.financial;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class NotaCreditoAllocationTests {
    private static BigDecimal b(String n) { return new BigDecimal(n); }
    @Test void emissaoGeraCreditoSemCompensarDivida() {
        var r=NotaCreditoAllocation.emitir(b("123"), b("0"), b("123"), b("123"));
        assertEquals(b("123.00"),r.creditoDisponivel()); assertEquals(b("123.00"),r.dividaAberta());
    }
    @Test void compensacaoZeroPreservaPosicoesMesmoComSaldoLiquidoZero() {
        var r=NotaCreditoAllocation.compensar(b("123"),b("123"),b("0"));
        assertEquals(b("123.00"),r.creditoRemanescente()); assertEquals(b("123.00"),r.dividaRemanescente());
    }
    @Test void aplicacaoExpressaParcial() {
        var r=NotaCreditoAllocation.compensar(b("50"),b("123"),b("30"));
        assertEquals(b("30.00"),r.aplicado()); assertEquals(b("20.00"),r.creditoRemanescente()); assertEquals(b("93.00"),r.dividaRemanescente());
    }
    @Test void aplicacaoExpressaTotal() {
        var r=NotaCreditoAllocation.compensar(b("123"),b("123"),b("123"));
        assertEquals(b("0.00"),r.creditoRemanescente()); assertEquals(b("0.00"),r.dividaRemanescente());
    }
    @Test void notaSobreFacturaPagaPermaneceCredito() {
        var r=NotaCreditoAllocation.emitir(b("123"),b("0"),b("0"),b("123"));
        assertEquals(b("123.00"),r.creditoDisponivel()); assertEquals(b("0.00"),r.dividaAberta());
    }
    @Test void limiteDeRectificacaoNaoConsomeCreditoAnteriorNaoAplicado() {
        var r=NotaCreditoAllocation.emitir(b("123"),b("30"),b("123"),b("20"));
        assertEquals(b("20.00"),r.creditoDisponivel()); assertEquals(b("123.00"),r.dividaAberta());
        assertThrows(IllegalArgumentException.class,()->NotaCreditoAllocation.emitir(b("123"),b("100"),b("23"),b("24")));
    }
    @Test void bloqueiaAplicacaoSemCreditoOuDividaSuficientesEFraccoesDeCentimo() {
        assertThrows(IllegalArgumentException.class,()->NotaCreditoAllocation.compensar(b("30"),b("123"),b("31")));
        assertThrows(IllegalArgumentException.class,()->NotaCreditoAllocation.compensar(b("123"),b("30"),b("31")));
        assertThrows(IllegalArgumentException.class,()->NotaCreditoAllocation.emitir(b("123"),b("0"),b("123"),b("1.001")));
    }
}
