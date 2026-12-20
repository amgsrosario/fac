package com.ar2lda.fac.financial;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Cálculo de uma entrada de dinheiro; não emite recibos nem movimenta saldos. */
public final class RecebimentoPorContaAllocation {
    private RecebimentoPorContaAllocation() {}
    public record Distribuicao(BigDecimal recebido, BigDecimal imputado, BigDecimal porConta) {}

    public static Distribuicao distribuir(BigDecimal recebido, BigDecimal imputado, boolean confirmadoPorConta) {
        BigDecimal pago = euros(recebido, "Valor recebido");
        BigDecimal aplicado = euros(imputado, "Valor imputado");
        if (pago.signum() <= 0 || aplicado.signum() < 0 || aplicado.compareTo(pago) > 0) {
            throw new IllegalArgumentException("O valor imputado deve estar entre zero e o montante recebido");
        }
        BigDecimal credito = pago.subtract(aplicado);
        if (credito.signum() > 0 && !confirmadoPorConta) {
            throw new IllegalArgumentException("Confirme o registo do valor remanescente por conta");
        }
        return new Distribuicao(pago, aplicado, credito);
    }

    private static BigDecimal euros(BigDecimal valor, String campo) {
        Objects.requireNonNull(valor, campo + " obrigatório");
        try { return valor.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException erro) { throw new IllegalArgumentException(campo + " exige cêntimos exactos", erro); }
    }
}
