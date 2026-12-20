package com.ar2lda.fac.fiscal.saft;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.xml.parsers.DocumentBuilderFactory;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SaftReceiptCoverageTests {
    private JdbcTemplate db;
    private SaftFtExport exporter;
    private SaftFtExport.Evidence evidence;
    private Map<String,Object> invoice,receipt,line;
    private final LocalDate date=LocalDate.of(2026,11,26);
    private SaftFtExport.Installation installation;

    @BeforeEach void setUp() {
        db=mock(JdbcTemplate.class); exporter=new SaftFtExport(db); evidence=mock(SaftFtExport.Evidence.class);
        when(evidence.verifiesReceipt(3)).thenReturn(true);
        var day=Date.valueOf(date);
        invoice=new HashMap<>(Map.of("id",7L,"estado","EMITIDO","id_cliente",1101L,"numero_documento",7L,
                "serie","DEMO26","data_emissao",day,"valor_total",money("14.13"),"numero_documento_completo","FT DEMO26/7"));
        invoice.put("tipo_documento_codigo_fiscal","FT"); invoice.put("cliente_nif","599100011"); invoice.put("cliente_nome","Demo");
        invoice.put("cliente_morada","Rua Demo"); invoice.put("cliente_localidade","Lisboa"); invoice.put("cliente_cod_postal","1000-001"); invoice.put("cliente_pais","PT");
        when(evidence.isOwnNormalVatInvoice(7)).thenReturn(true);
        when(evidence.signature(7,"FT DEMO26/7")).thenReturn(new SaftFtExport.Signature("signature","1"));
        when(evidence.matchesHistoricalKeyVersion(7,"FT DEMO26/7","1")).thenReturn(true);
        when(evidence.verifiesHash(eq(7L),eq("FT DEMO26/7"),any())).thenReturn(true);
        receipt=new HashMap<>(Map.of("id_cliente",1101L,"id_tipo_documento","RC","serie","DEMO26","numero_documento",3L,
                "data_emissao",day,"atcud","DEMO-RC-3","id_emissor","admin.demo",
                "momento_emissao",Timestamp.from(Instant.parse("2026-11-26T10:00:00Z")),
                "valor_pagamento_bruto",money("14.13"),"valor_pagamento_liquido",money("14.13")));
        receipt.put("valor_desconto_financeiro",BigDecimal.ZERO);
        line=new HashMap<>(Map.of("id_documento_comercial",7L,"id_moeda","EUR","id_tipo_documento","FT",
                "numero_documento",7L,"serie_documento","DEMO26","data_documento",day,
                "valor_documento",money("14.13"),"valor_pendente_antes",money("14.13"),
                "valor_pagamento_bruto",money("14.13"),"valor_pagamento_liquido",money("14.13")));
        line.put("valor_pendente",BigDecimal.ZERO); line.put("novo_valor_pendente",BigDecimal.ZERO);
        line.put("valor_desconto_financeiro",BigDecimal.ZERO);
        line.put("receipt_id",3L); line.put("anulado",false);
        line.put("momento_emissao",receipt.get("momento_emissao"));
        when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(receipt);
        when(db.queryForList(contains("linha_documento_financeiro"),any(Object[].class))).thenReturn(List.of(line));
        when(db.queryForList(contains("select * from documento_comercial"),any(Object[].class))).thenReturn(List.of(invoice));
        when(db.queryForList(contains("select l.*,d.id"),any(Object[].class))).thenAnswer(x -> {
            var historical=new HashMap<>(line); historical.put("receipt_type","RC"); historical.put("receipt_serie","DEMO26"); historical.put("receipt_number",3L); return List.of(historical);
        });
        when(db.queryForList(contains("select valor_pendente from pendente"),any(Object[].class))).thenAnswer(x -> List.of(Map.of("valor_pendente",line.get("novo_valor_pendente"))));
        installation=new SaftFtExport.Installation(date,date,date,ZoneId.of("Europe/Lisbon"),"Global","id","509999999","demo","1",1,Map.of("FT","FT"),Set.of(),false);
    }
    private BigDecimal money(String value) { return new BigDecimal(value); }
    private List<SaftFtExport.ReceiptReconciliation> run() throws Exception {
        var document=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var source=document.createElementNS(SaftFtExport.NAMESPACE,"SourceDocuments"); document.appendChild(source);
        return exporter.receipts(source,List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","EMITIDO")),List.of(invoice),evidence,installation,new HashMap<>());
    }
    @Test void fullReceiptIsLinkedToInvoice() throws Exception {
        assertThat(run()).containsExactly(new SaftFtExport.ReceiptReconciliation("RC DEMO26/3","FT DEMO26/7",money("14.13"),"EMITIDO"));
    }
    @Test void missingEvidenceBlocks() {
        when(evidence.verifiesReceipt(3)).thenReturn(false);
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("prova original");
    }
    @Test void missingLinkIdentifiesReceipt() {
        when(db.queryForList(contains("select l.*,p.id_documento_comercial"),any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("RC DEMO26/3: sem vínculo financeiro válido");
    }
    @Test void receiptWithUnallocatedCashBlocksIncompleteExport() {
        receipt.put("valor_pagamento_liquido",money("37.13"));
        receipt.put("valor_pagamento_bruto",money("37.13"));
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class)
                .hasMessageContaining("total das imputações divergente");
    }
    @Test void receiptEntirelyOnAccountBlocksIncompleteExport() {
        when(db.queryForList(contains("linha_documento_financeiro"),any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class)
                .hasMessageContaining("sem vínculo financeiro válido");
    }
    @Test void partialReceiptReconciles() throws Exception {
        line.put("valor_pagamento_liquido",money("1.00")); line.put("valor_pagamento_bruto",money("1.00")); line.put("novo_valor_pendente",money("13.13"));
        receipt.put("valor_pagamento_liquido",money("1.00")); receipt.put("valor_pagamento_bruto",money("1.00"));
        assertThat(run()).containsExactly(new SaftFtExport.ReceiptReconciliation("RC DEMO26/3","FT DEMO26/7",money("1.00"),"EMITIDO"));
    }
    @Test void discountBlocks() {
        line.put("valor_desconto_financeiro",money("1.00"));
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("desconto");
    }
    @Test void mismatchedInvoiceBlocks() {
        line.put("id_documento_comercial",8L);
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("ligação");
    }
    @Test void receiptUsesCreditAndRejectsBrokenHistory() throws Exception {
        var document=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var source=document.createElementNS(SaftFtExport.NAMESPACE,"SourceDocuments"); document.appendChild(source);
        exporter.receipts(source,List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","EMITIDO")),List.of(invoice),evidence,installation,new HashMap<>());
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"CreditAmount").item(0).getTextContent()).isEqualTo("14.13");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"TotalCredit").item(0).getTextContent()).isEqualTo("14.13");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"TotalDebit").item(0).getTextContent()).isEqualTo("0");
        line.put("valor_pendente_antes",money("14.12"));
        assertThatThrownBy(this::run).isInstanceOf(SaftFtExport.Refusal.class);
    }
    @Test void receiptCanReferenceEarlierPeriodInvoice() throws Exception {
        var earlier=Date.valueOf("2026-10-25"); invoice.put("data_emissao",earlier); line.put("data_documento",earlier);
        var document=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var source=document.createElementNS(SaftFtExport.NAMESPACE,"SourceDocuments"); document.appendChild(source);
        assertThat(exporter.receipts(source,List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","EMITIDO")),List.of(),evidence,installation,new HashMap<>()))
                .containsExactly(new SaftFtExport.ReceiptReconciliation("RC DEMO26/3","FT DEMO26/7",money("14.13"),"EMITIDO"));
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"InvoiceDate").item(0).getTextContent()).isEqualTo("2026-10-25");
        verify(db).queryForList(contains("d.data_emissao<=?"),eq(7L),eq(date));
    }
    @Test void inventoryCoversVoidedAndRejectsForeignCurrencyReceipts() {
        when(evidence.supportsFullReceipts()).thenReturn(true);
        assertThat(SaftFtExport.isCovered(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO"),installation,evidence)).isTrue();
        assertThat(SaftFtExport.isCovered(new SaftFtExport.Item("financial",3,"RC",null,"USD","EMITIDO"),installation,evidence)).isFalse();
        assertThat(SaftFtExport.isCovered(new SaftFtExport.Item("financial",3,"OTHER",null,"EUR","EMITIDO"),installation,evidence)).isFalse();
    }
    @Test void voidedReceiptKeepsLineButNotControlTotal() throws Exception {
        line.put("anulado",true);
        var audit=Map.<String,Object>of("data_hora",Timestamp.from(Instant.parse("2026-11-26T10:01:00Z")),"utilizador_id","operator","referencia","RC DEMO26/3");
        when(db.queryForList(contains("from auditoria_evento"),any(Object[].class))).thenReturn(List.of(audit));
        var document=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var source=document.createElementNS(SaftFtExport.NAMESPACE,"SourceDocuments"); document.appendChild(source);
        exporter.receipts(source,List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO")),List.of(invoice),evidence,installation,new HashMap<>());
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"PaymentStatus").item(0).getTextContent()).isEqualTo("A");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"SourceID").item(0).getTextContent()).isEqualTo("operator");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"CreditAmount").item(0).getTextContent()).isEqualTo("14.13");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"TotalCredit").item(0).getTextContent()).isEqualTo("0");
        assertThat(source.getElementsByTagNameNS(SaftFtExport.NAMESPACE,"NumberOfEntries").item(0).getTextContent()).isEqualTo("1");
    }
    @Test void voidedReceiptWithoutAuditBlocks() {
        when(db.queryForList(contains("from auditoria_evento"),any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> {
            var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            exporter.receipts(doc.createElement("SourceDocuments"),List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO")),List.of(invoice),evidence,installation,new HashMap<>());
        }).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("prova da anulação");
    }
    @Test void voidThenNewReceiptPreservesHistory() throws Exception {
        line.put("anulado",true);
        var first=new HashMap<>(line); first.put("receipt_type","RC"); first.put("receipt_serie","DEMO26"); first.put("receipt_number",3L);
        var second=new HashMap<>(first); second.put("receipt_id",4L); second.put("receipt_number",4L); second.put("anulado",false);
        second.put("momento_emissao",Timestamp.from(Instant.parse("2026-11-26T10:02:00Z")));
        when(evidence.verifiesReceipt(4)).thenReturn(true);
        when(db.queryForList(contains("select l.*,d.id"),any(Object[].class))).thenReturn(List.of(first,second));
        when(db.queryForList(contains("from auditoria_evento"),any(Object[].class))).thenReturn(List.of(Map.of("data_hora",Timestamp.from(Instant.parse("2026-11-26T10:01:00Z")),"utilizador_id","operator","referencia","RC DEMO26/3")));
        var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var source=doc.createElementNS(SaftFtExport.NAMESPACE,"SourceDocuments");doc.appendChild(source);
        assertThat(exporter.receipts(source,List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO")),List.of(invoice),evidence,installation,new HashMap<>())).hasSize(1);
    }
    @Test void ambiguousAuditBlocks() {
        var event=Map.<String,Object>of("data_hora",Timestamp.from(Instant.parse("2026-11-26T10:01:00Z")),"utilizador_id","operator","referencia","RC DEMO26/3");
        when(db.queryForList(contains("from auditoria_evento"),any(Object[].class))).thenReturn(List.of(event,event));
        assertThatThrownBy(() -> {
            var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            exporter.receipts(doc.createElement("SourceDocuments"),List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO")),List.of(invoice),evidence,installation,new HashMap<>());
        }).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("ambígua");
    }
    @Test void cancellationBeforeIssueBlocks() {
        when(db.queryForList(contains("from auditoria_evento"),any(Object[].class))).thenReturn(List.of(Map.of("data_hora",Timestamp.from(Instant.parse("2026-11-26T09:59:00Z")),"utilizador_id","operator","referencia","RC DEMO26/3")));
        assertThatThrownBy(() -> {
            var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            exporter.receipts(doc.createElement("SourceDocuments"),List.of(new SaftFtExport.Item("financial",3,"RC",null,"EUR","ANULADO")),List.of(invoice),evidence,installation,new HashMap<>());
        }).isInstanceOf(SaftFtExport.Refusal.class).hasMessageContaining("data de anulação inválida");
    }
}
