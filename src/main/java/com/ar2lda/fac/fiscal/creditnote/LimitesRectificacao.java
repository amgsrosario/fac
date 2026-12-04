package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Verificação de limites históricos; não recalcula impostos nem emite documentos. */
public final class LimitesRectificacao {
    private LimitesRectificacao() {}

    public record Valores(BigDecimal quantidade, BigDecimal base, BigDecimal imposto) {}

    /** Os valores anteriores devem resultar das rectificações válidas e persistidas da mesma linha. */
    public static void validar(Valores original, Valores anteriores, Valores proposta) {
        Objects.requireNonNull(original, "origem obrigatória");
        Objects.requireNonNull(anteriores, "histórico obrigatório");
        Objects.requireNonNull(proposta, "rectificação obrigatória");
        BigDecimal quantidade = validarCampo("quantidade", original.quantidade(), anteriores.quantidade(), proposta.quantidade(), 6, 6);
        BigDecimal base = validarCampo("base tributável", original.base(), anteriores.base(), proposta.base(), 6, 2);
        BigDecimal imposto = validarCampo("imposto", original.imposto(), anteriores.imposto(), proposta.imposto(), 6, 2);
        if (quantidade.signum() == 0 && base.signum() == 0 && imposto.signum() == 0)
            throw new IllegalArgumentException("Rectificação sem valores");
    }

    /** Fecho monetário conservador: não exige devolução integral da quantidade. */
    public static void validarIntegral(Valores original, Valores anteriores, Valores proposta) {
        validar(original, anteriores, proposta);
        if (anteriores.base().add(proposta.base()).compareTo(original.base()) != 0
                || anteriores.imposto().add(proposta.imposto()).compareTo(original.imposto()) != 0)
            throw new IllegalArgumentException("Rectificação integral deixa resíduo histórico por validar");
    }

    private static BigDecimal validarCampo(String nome, BigDecimal original, BigDecimal anterior,
                                            BigDecimal proposto, int escalaHistorica, int escalaProposta) {
        BigDecimal o = exacto(original, escalaHistorica, nome);
        BigDecimal a = exacto(anterior, escalaHistorica, nome);
        BigDecimal p = exacto(proposto, escalaProposta, nome);
        if (o.signum() < 0 || a.signum() < 0 || p.signum() < 0 || a.add(p).compareTo(o) > 0)
            throw new IllegalArgumentException("Rectificação excede " + nome + " histórico");
        return p;
    }

    private static BigDecimal exacto(BigDecimal valor, int escala, String nome) {
        Objects.requireNonNull(valor, nome + " em falta");
        try { return valor.setScale(escala, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException e) { throw new IllegalArgumentException(nome + " excede precisão permitida", e); }
    }
}
