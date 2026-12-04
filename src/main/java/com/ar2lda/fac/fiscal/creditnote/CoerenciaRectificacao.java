package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Verificação conservadora de montantes fechados, sem consultar taxas actuais. */
public final class CoerenciaRectificacao {
    private CoerenciaRectificacao() {}

    public static void validar(BigDecimal base, BigDecimal taxa, BigDecimal iva,
                               String categoria, String tratamento, String motivo, String fundamento) {
        Objects.requireNonNull(base, "base obrigatória");
        Objects.requireNonNull(taxa, "taxa histórica obrigatória");
        Objects.requireNonNull(iva, "IVA obrigatório");
        if (base.signum() <= 0 || taxa.signum() < 0 || iva.signum() < 0)
            throw new IllegalArgumentException("Base deve ser positiva; IVA e taxa não podem ser negativos");
        try {
            base = base.setScale(2, RoundingMode.UNNECESSARY);
            iva = iva.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException erro) {
            throw new IllegalArgumentException("Os montantes da NC exigem cêntimos exactos", erro);
        }
        if (!"NORMAL".equals(tratamento))
            throw new IllegalArgumentException("Tratamento histórico não suportado sem validação fiscal");
        if ("ISENTA".equals(categoria)) {
            if (taxa.signum() != 0 || iva.signum() != 0 || !"M07".equals(motivo)
                    || fundamento == null || fundamento.isBlank())
                throw new IllegalArgumentException("Isenção histórica incompleta ou incoerente");
        } else {
            if (categoria == null || !java.util.Set.of("NORMAL", "REDUZIDA", "INTERMEDIA").contains(categoria)
                    || taxa.signum() == 0 || (motivo != null && !motivo.isBlank())
                    || (fundamento != null && !fundamento.isBlank()))
                throw new IllegalArgumentException("Tributação histórica incompleta ou incoerente");
            BigDecimal esperado = base.multiply(taxa).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
            if (esperado.compareTo(iva) != 0)
                throw new IllegalArgumentException("IVA incompatível com a base e a taxa histórica");
        }
    }
}
