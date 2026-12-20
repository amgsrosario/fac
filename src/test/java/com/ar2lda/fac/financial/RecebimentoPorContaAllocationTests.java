package com.ar2lda.fac.financial;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RecebimentoPorContaAllocationTests {
    private BigDecimal m(String n) { return new BigDecimal(n); }

    @Test void receiptCanCoverInvoiceAndLeaveConfirmedCredit() {
        var d = RecebimentoPorContaAllocation.distribuir(m("123"), m("100"), true);
        assertThat(d.recebido()).isEqualByComparingTo("123.00");
        assertThat(d.imputado()).isEqualByComparingTo("100.00");
        assertThat(d.porConta()).isEqualByComparingTo("23.00");
    }
    @Test void wholeReceiptCanBeHeldOnAccount() {
        assertThat(RecebimentoPorContaAllocation.distribuir(m("123"),m("0"),true).porConta()).isEqualByComparingTo("123.00");
    }
    @Test void excessMustBeConfirmedAndCannotExceedCash() {
        assertThatThrownBy(() -> RecebimentoPorContaAllocation.distribuir(m("123"),m("100"),false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecebimentoPorContaAllocation.distribuir(m("100"),m("123"),true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecebimentoPorContaAllocation.distribuir(m("123.001"),m("0"),true)).isInstanceOf(IllegalArgumentException.class);
    }
}
