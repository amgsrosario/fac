package com.ar2lda.fac.fiscal.creditnote;

import java.math.BigDecimal;

/** Escopo experimental conservador: sem inferir regra fiscal para resíduos. */
public final class RectificacaoHistoricaSegura {
    private RectificacaoHistoricaSegura() {}

    public static void validar(LimitesRectificacao.Valores original, LimitesRectificacao.Valores anteriores,
                               LimitesRectificacao.Valores proposta, BigDecimal taxa, String categoria,
                               String tratamento, String motivo, String fundamento, boolean integral) {
        if (integral) LimitesRectificacao.validarIntegral(original, anteriores, proposta);
        else LimitesRectificacao.validar(original, anteriores, proposta);
        coerencia(original, taxa, categoria, tratamento, motivo, fundamento);
        if (anteriores.base().signum()!=0 || anteriores.imposto().signum()!=0)
            coerencia(anteriores, taxa, categoria, tratamento, motivo, fundamento);
        coerencia(proposta, taxa, categoria, tratamento, motivo, fundamento);
        // Não escolher uma regra para diferenças acumuladas de IVA sem parecer fiscal.
        coerencia(new LimitesRectificacao.Valores(anteriores.quantidade().add(proposta.quantidade()),
                anteriores.base().add(proposta.base()), anteriores.imposto().add(proposta.imposto())),
                taxa, categoria, tratamento, motivo, fundamento);
    }

    private static void coerencia(LimitesRectificacao.Valores valores, BigDecimal taxa, String categoria,
                                  String tratamento, String motivo, String fundamento) {
        CoerenciaRectificacao.validar(valores.base(), taxa, valores.imposto(), categoria, tratamento, motivo, fundamento);
    }
}
