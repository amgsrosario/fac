package com.ar2lda.fac.financial;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Cálculos puros: não emitem documentos, não movimentam caixa nem substituem transacções. */
public final class NotaCreditoAllocation {
    private NotaCreditoAllocation() {}

    public record CreditoEmitido(BigDecimal creditoDisponivel, BigDecimal dividaAberta) {}
    public record Compensacao(BigDecimal aplicado, BigDecimal creditoRemanescente, BigDecimal dividaRemanescente) {}

    /** Emitir crédito não compensa por si só nenhuma dívida. */
    public static CreditoEmitido emitir(BigDecimal original, BigDecimal creditoAnterior,
                                        BigDecimal dividaAberta, BigDecimal valorNota) {
        BigDecimal total = euros(original, "valor original");
        BigDecimal anterior = euros(creditoAnterior, "crédito anterior");
        BigDecimal divida = euros(dividaAberta, "dívida aberta");
        BigDecimal nota = euros(valorNota, "valor da nota");
        if (total.signum() <= 0 || nota.signum() <= 0 || anterior.signum() < 0 || divida.signum() < 0)
            throw new IllegalArgumentException("Valores monetários inválidos");
        BigDecimal porCorrigir = total.subtract(anterior);
        if (porCorrigir.signum() < 0 || divida.compareTo(total) > 0)
            throw new IllegalArgumentException("A dívida ou créditos anteriores são inconsistentes com a factura");
        if (nota.compareTo(porCorrigir) > 0)
            throw new IllegalArgumentException("A nota excede o valor ainda não rectificado da factura");
        return new CreditoEmitido(nota, divida);
    }

    /** Calcula uma aplicação expressamente escolhida; zero deixa ambas as posições abertas. */
    public static Compensacao compensar(BigDecimal creditoDisponivel, BigDecimal dividaAberta, BigDecimal valorEscolhido) {
        BigDecimal credito = euros(creditoDisponivel, "crédito disponível");
        BigDecimal divida = euros(dividaAberta, "dívida aberta");
        BigDecimal escolhido = euros(valorEscolhido, "valor escolhido");
        if (credito.signum() < 0 || divida.signum() < 0 || escolhido.signum() < 0
                || escolhido.compareTo(credito) > 0 || escolhido.compareTo(divida) > 0)
            throw new IllegalArgumentException("A compensação deve estar entre zero e os valores disponíveis");
        return new Compensacao(escolhido, credito.subtract(escolhido), divida.subtract(escolhido));
    }

    private static BigDecimal euros(BigDecimal valor, String campo) {
        Objects.requireNonNull(valor, campo + " obrigatório");
        try { return valor.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException erro) { throw new IllegalArgumentException(campo + " exige cêntimos exactos", erro); }
    }
}
