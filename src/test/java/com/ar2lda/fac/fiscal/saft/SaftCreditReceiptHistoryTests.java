package com.ar2lda.fac.fiscal.saft;

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SaftCreditReceiptHistoryTests {
    JdbcTemplate db; SaftFtExport exporter; SaftFtExport.Evidence proof;
    Map<String,Object> movement;
    static BigDecimal m(String s) { return new BigDecimal(s); }
    static Timestamp t(String s) { return Timestamp.valueOf("2026-11-30 " + s); }
    @BeforeEach void setup() {
        db=mock(JdbcTemplate.class); exporter=new SaftFtExport(db); proof=mock(SaftFtExport.Evidence.class);
        when(proof.supportsCreditNotes()).thenReturn(true);
        when(proof.verifiesReceipt(3)).thenReturn(true);
        when(proof.isOwnNormalVatInvoice(anyLong())).thenReturn(true);
        when(proof.signature(anyLong(),anyString())).thenReturn(new SaftFtExport.Signature("signed","1"));
        when(proof.matchesHistoricalKeyVersion(anyLong(),anyString(),anyString())).thenReturn(true);
        when(proof.verifiesHash(anyLong(),anyString(),any())).thenReturn(true);
        Map<String,Object> receipt=new HashMap<>();
        receipt.put("receipt_id",3L); receipt.put("receipt_type","RC"); receipt.put("receipt_serie","D"); receipt.put("receipt_number",3L);
        receipt.put("anulado",false); receipt.put("momento_emissao",t("12:00:00")); receipt.put("valor_pagamento_bruto",m("93.00"));
        receipt.put("valor_pendente_antes",m("93.00")); receipt.put("novo_valor_pendente",m("0.00"));
        when(db.queryForList(contains("select l.*,d.id"),any(Object[].class))).thenReturn(List.of(receipt));
        movement=new HashMap<>(); movement.put("documento_nc_id",5L); movement.put("valor",m("30.00")); movement.put("movimento_em",t("11:00:00")); movement.put("emissao_nc",t("10:00:00"));
        when(db.queryForList(contains("from nc_aplicacao_origem a join pendente"),any(Object[].class))).thenAnswer(i->List.of(movement));
        Map<String,Object> note=new HashMap<>(Map.of("id",5L,"estado","EMITIDO","anulado",false,"numero_documento_completo","NC D/1","id_cliente",1L,"id_moeda","EUR","valor_total",m("30.00")));
        when(db.queryForList(contains("select * from documento_comercial"),any(Object[].class))).thenReturn(List.of(note));
        when(db.queryForList(contains("select id_cliente,id_moeda from documento_comercial"),any(Object[].class))).thenReturn(List.of(Map.of("id_cliente",1L,"id_moeda","EUR")));
        when(db.queryForList(contains("as aplicado"),any(Object[].class))).thenReturn(List.of(Map.of("valor",m("30.00"),"aplicado",m("30.00"))));
        Map<String,Object> ref=new HashMap<>(Map.of("documento_origem_id",9L,"numero_origem","FT D/9","numero_documento_completo","FT D/9","data_origem",Date.valueOf("2026-11-30"),"data_emissao",Date.valueOf("2026-11-30"),"id_cliente",1L,"id_moeda","EUR","estado","EMITIDO","anulado",false));
        ref.put("valor",m("30.00")); ref.put("motivo","correcção");
        when(db.queryForList(contains("select r.documento_origem_id"),any(Object[].class))).thenReturn(List.of(ref));
        when(db.queryForList(contains("select x.linha_nc_id"),any(Object[].class))).thenReturn(List.of(Map.of("linha_nc_id",1L,"linha_origem_id",2L)));
    }
    void runHistory() throws Throwable {
        var method=SaftFtExport.class.getDeclaredMethod("verifyReceiptHistory",long.class,String.class,BigDecimal.class,LocalDate.class,SaftFtExport.Evidence.class);
        method.setAccessible(true);
        try { method.invoke(exporter,7L,"FT D/7",m("123.00"),LocalDate.of(2026,11,30),proof); }
        catch (InvocationTargetException e) { throw e.getCause(); }
    }
    @Test void creditBeforeReceiptReconciles() { assertThatCode(this::runHistory).doesNotThrowAnyException(); }
    @Test void creditBeforeNoteEmissionIsRefused() {
        movement.put("movimento_em",t("09:00:00"));
        assertThatThrownBy(this::runHistory).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("anterior à emissão");
    }
    @Test void missingCreditDoesNotReconcile() {
        when(db.queryForList(contains("from nc_aplicacao_origem a join pendente"),any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(this::runHistory).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("sequência de saldos");
    }
    @Test void excessiveCreditIsRefused() {
        when(db.queryForList(contains("as aplicado"),any(Object[].class))).thenReturn(List.of(Map.of("valor",m("30.00"),"aplicado",m("30.01"))));
        assertThatThrownBy(this::runHistory).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("excedem");
    }
    @Test void creditForAnotherCustomerIsRefused() {
        when(db.queryForList(contains("select id_cliente,id_moeda from documento_comercial"),any(Object[].class)))
                .thenReturn(List.of(Map.of("id_cliente",2L,"id_moeda","EUR")));
        assertThatThrownBy(this::runHistory).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("cliente ou moeda");
    }
}
