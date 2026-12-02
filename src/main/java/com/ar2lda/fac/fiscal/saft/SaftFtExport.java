package com.ar2lda.fac.fiscal.saft;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Internal laboratory only. No operational endpoint or production source for unresolved fiscal facts. */
@Service
@Profile({"saft-ft-eur-lab", "demo"})
public class SaftFtExport {
    public static final String NAMESPACE = "urn:OECD:StandardAuditFile-Tax:PT_1.04_01";

    public record Installation(LocalDate start, LocalDate end, LocalDate generated, ZoneId zone,
                               String taxEntity, String companyId, String producerTaxId, String productId,
                               String version, int certificate, Map<String,String> enabledTypes,
                               Set<String> disabledTypes, boolean supplierRequired) {
        public Installation {
            enabledTypes = Map.copyOf(enabledTypes);
            disabledTypes = Set.copyOf(disabledTypes);
        }
    }

    public record Signature(String hash, String keyVersion) {}
    public record LineFacts(String taxCode, String productType, String productNumberCode, BigDecimal headerDiscountShare) {}

    /** The caller supplies explicit synthetic evidence in this increment. No lookup defaults. */
    public interface Evidence {
        Signature signature(long invoice, String number);
        /** Resolve the documented historical key version independently of the candidate. */
        boolean matchesHistoricalKeyVersion(long invoice, String number, String candidate);
        /** Verify the candidate against the original signed payload and the historical public key. */
        boolean verifiesHash(long invoice, String number, Signature candidate);
        LineFacts line(long invoice, long line);
        boolean isOwnNormalVatInvoice(long invoice);
        default boolean supportsImmediateFr() { return false; }
        default boolean supportsFullReceipts() { return false; }
        default boolean verifiesReceipt(long receipt) { return false; }
    }

    /** A caller must supply the pinned XSD 1.1 validator before any bytes are released. */
    public interface Validator {
        void validate(byte[] xml);
    }

    public record Reconciliation(String number, String status, BigDecimal net, BigDecimal vat, BigDecimal total) {}
    public record ReceiptReconciliation(String number, String invoice, BigDecimal amount, String status) {}
    public record Result(byte[] xml, int count, BigDecimal totalCredit, List<Reconciliation> reconciliation,
                         List<ReceiptReconciliation> receipts) {
        public Result { xml = xml.clone(); reconciliation = List.copyOf(reconciliation); receipts = List.copyOf(receipts); }
        @Override public byte[] xml() { return xml.clone(); }
    }

    public static final class Refusal extends IllegalStateException {
        public Refusal(String message) { super(message); }
    }

    private final JdbcTemplate db;

    public SaftFtExport(JdbcTemplate db) { this.db = db; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
    public Result export(Installation installation, Evidence evidence, Validator validator) {
        check(installation != null && evidence != null && validator != null, "Installation, evidence and XSD validator required");
        var start = installation.start();
        var end = installation.end();
        check(start != null && end != null && installation.generated() != null && installation.zone() != null
                && !end.isBefore(start) && !end.isAfter(installation.generated())
                && end.isBefore(start.plusYears(1)), "Invalid fiscal period");
        var inventory = inventory(start, end);
        check(!installation.supplierRequired(), "Supplier: applicable family without a legitimate source");
        check(!installation.enabledTypes().isEmpty(), "Enabled documentary types required");
        installation.enabledTypes().forEach((code,type) ->
                check("FT".equals(type) || "FR".equals(type) && evidence.supportsImmediateFr(), "Enabled type without coverage: " + code + "/" + type));
        var coveredConfiguration = new HashSet<>(installation.enabledTypes().keySet());
        check(Collections.disjoint(coveredConfiguration,installation.disabledTypes()),
                "Type cannot be both enabled and disabled");
        coveredConfiguration.addAll(installation.disabledTypes());
        check(coveredConfiguration.equals(new HashSet<>(db.queryForList("select id from tipodocumento",String.class))),
                "Configured documentary types differ from the installation inventory");
        var configuredFt = db.queryForList("""
                select id from tipodocumento
                where codigo_fiscal='FT' and not liquidacao_imediata and fiscal_catalog_revision is not null
                """, String.class);
        check(configuredFt.containsAll(installation.enabledTypes().entrySet().stream().filter(e -> "FT".equals(e.getValue())).map(Map.Entry::getKey).toList()),
                "Enabled type is not a governed deferred FT");
        var configuredFr=db.queryForList("""
                select t.id from tipodocumento t join fiscal_catalog_revision r
                on r.fiscal_code=t.fiscal_catalog_code and r.revision=t.fiscal_catalog_revision
                where t.codigo_fiscal='FT' and t.liquidacao_imediata and r.definition->'semantics'->>'externalType'='FR'
                """,String.class);
        check(configuredFr.containsAll(installation.enabledTypes().entrySet().stream().filter(e -> "FR".equals(e.getValue())).map(Map.Entry::getKey).toList()),
                "Enabled type is not a governed immediate FR");
        // Always inspect commercial and fiscal receipts before filtering; internal SETTLE is not a document.
        for (var item : inventory) {
            check(isCovered(item,installation,evidence),
                    "Document without coverage: " + item);
        }
        for (var item : inventory)
            if ("commercial".equals(item.family()))
                check(evidence.isOwnNormalVatInvoice(item.id()),"Unproved regime or provenance: invoice " + item.id());

        List<Map<String,Object>> invoices = db.queryForList("""
                select * from documento_comercial
                where data_emissao between ? and ? and (estado<>'RASCUNHO' or numero_documento is not null)
                order by id
                """, start, end);
        check(invoices.stream().map(r -> id(r,"id")).toList().equals(inventory.stream().filter(i -> "commercial".equals(i.family())).map(Item::id).toList()),
                "Inventory and extraction differ");
        var lines = db.queryForList("""
                select l.* from linha_documento_comercial l
                join documento_comercial d on d.id=l.id_documento_comercial
                where d.data_emissao between ? and ? and (d.estado<>'RASCUNHO' or d.numero_documento is not null)
                order by l.id_documento_comercial,l.numero_linha,l.id
                """, start, end);
        Map<Long,List<Map<String,Object>>> byInvoice = new LinkedHashMap<>();
        lines.forEach(l -> byInvoice.computeIfAbsent(id(l,"id_documento_comercial"), k -> new ArrayList<>()).add(l));

        Document xml = document();
        Element root = xml.createElementNS(NAMESPACE,"AuditFile");
        xml.appendChild(root);
        var issuer = db.queryForMap("select * from empresa where id=1");
        header(root,installation,issuer);
        Element master = node(root,"MasterFiles");
        Element source = node(root,"SourceDocuments");
        Element sales = node(source,"SalesInvoices");
        value(sales,"NumberOfEntries",invoices.size());
        value(sales,"TotalDebit",BigDecimal.ZERO);
        Element totalCredit = value(sales,"TotalCredit",BigDecimal.ZERO);

        Map<String,Customer> customers = new TreeMap<>();
        Map<String,Product> products = new TreeMap<>();
        Map<String,BigDecimal> rates = new TreeMap<>();
        Set<String> numbers = new HashSet<>();
        BigDecimal credit = BigDecimal.ZERO;
        List<Reconciliation> reconciliation = new ArrayList<>();
        for (var invoice : invoices) {
            long id = id(invoice,"id");
            String number = required(invoice,"numero_documento_completo");
            check(numbers.add(number),"Duplicate InvoiceNo: " + number);
            check("PT".equals(invoice.get("fiscal_jurisdicao"))
                    && "CONTINENTE".equals(invoice.get("fiscal_territorio_fiscal"))
                    && "NORMAL".equals(invoice.get("fiscal_tratamento_liquidacao"))
                    && decimal(invoice,"valor_retencao").signum()==0,
                    number + ": unproved regime, withholding or settlement");
            check(required(issuer,"nif").equals(required(invoice,"emitente_nif")),number + ": issuer mismatch");
            String customerId = required(invoice,"id_cliente");
            var customer = new Customer(required(invoice,"cliente_nif"),required(invoice,"cliente_nome"),
                    address(invoice,"cliente_morada","cliente_morada1"),required(invoice,"cliente_localidade"),
                    required(invoice,"cliente_cod_postal"),required(invoice,"cliente_pais"));
            check("PT".equals(customer.country()),number + ": customer jurisdiction outside the fixture");
            consistent(customers,customerId,customer,"CustomerID");
            var signature = evidence.signature(id,number);
            check(signature != null && present(signature.hash()) && present(signature.keyVersion()),
                    number + ": Hash/HashControl source missing");
            check(!"0".equals(signature.hash()) && !"0".equals(signature.keyVersion()),number + ": placeholder signature");
            check(evidence.matchesHistoricalKeyVersion(id,number,signature.keyVersion()),
                    number + ": HashControl does not match the historical key version");
            check(evidence.verifiesHash(id,number,signature),number + ": Hash does not verify against original evidence");
            List<Map<String,Object>> invoiceLines = byInvoice.getOrDefault(id,List.of());
            check(!invoiceLines.isEmpty(),number + ": no lines");
            String type=invoice.get("projection_external_type") == null
                    ? required(invoice,"tipo_documento_codigo_fiscal") : required(invoice,"projection_external_type");
            Element item = invoice(sales,invoice,installation,signature,number,customerId,type);
            BigDecimal net = BigDecimal.ZERO;
            BigDecimal tax = BigDecimal.ZERO;
            BigDecimal discount = BigDecimal.ZERO;
            BigDecimal gross = BigDecimal.ZERO;
            Set<Long> lineNumbers = new HashSet<>();
            for (var row : invoiceLines) {
                long lineNumber = id(row,"numero_linha");
                check(lineNumbers.add(lineNumber),number + ": duplicate LineNumber " + lineNumber);
                var facts = evidence.line(id,id(row,"id"));
                check(facts != null,number + ": Line fiscal evidence missing on line " + lineNumber);
                var taxPointDate = resolveTaxPointDate(invoice, row);
                check(taxPointDate != null,number + ": TaxPointDate missing on line " + lineNumber);
                BigDecimal amount = decimal(row,"base_tributavel");
                BigDecimal vat = decimal(row,"valor_imposto");
                writeLine(item,row,facts,taxPointDate,products,rates);
                net = net.add(amount);
                tax = tax.add(vat);
                discount = discount.add(decimal(row,"valor_desconto")).add(headerShare(facts));
                gross = gross.add(decimal(row,"valor_bruto"));
            }
            same(discount,decimal(invoice,"valor_desconto"),number + ": unapportioned discount");
            same(gross,decimal(invoice,"valor_bruto"),number + ": gross before discounts mismatch");
            same(tax,decimal(invoice,"valor_iva_total"),number + ": TaxPayable mismatch");
            same(tax.add(net),decimal(invoice,"valor_total"),number + ": GrossTotal mismatch");
            var totals = node(item,"DocumentTotals");
            value(totals,"TaxPayable",tax);
            value(totals,"NetTotal",net);
            value(totals,"GrossTotal",net.add(tax));
            if ("FR".equals(type)) addImmediatePayment(totals,invoice);
            reconciliation.add(new Reconciliation(number,invoice.get("estado").toString(),net,tax,net.add(tax)));
            if (!"ANULADO".equals(invoice.get("estado"))) credit = credit.add(net);
        }
        totalCredit.setTextContent(credit.toPlainString());
        List<ReceiptReconciliation> receiptReconciliation = receipts(source, inventory, invoices, evidence, installation, customers);
        masters(master,customers,products,rates);
        byte[] bytes = serialize(xml);
        validator.validate(bytes.clone());
        return new Result(bytes,invoices.size(),credit,reconciliation,receiptReconciliation);
    }

    List<ReceiptReconciliation> receipts(Element source, List<Item> inventory, List<Map<String,Object>> invoices,
                                                  Evidence evidence, Installation installation, Map<String,Customer> customers) {
        var entries=inventory.stream().filter(item -> "financial".equals(item.family())).toList();
        if (entries.isEmpty()) return List.of();
        var payments=node(source,"Payments");
        value(payments,"NumberOfEntries",entries.size()); value(payments,"TotalDebit",BigDecimal.ZERO);
        Element paymentCredit=value(payments,"TotalCredit",BigDecimal.ZERO);
        BigDecimal credit=BigDecimal.ZERO; List<ReceiptReconciliation> result=new ArrayList<>(); Set<Long> verifiedHistories=new HashSet<>();
        for (var entry:entries) {
        long receiptId=entry.id();
        var receipt=db.queryForMap("select * from documento_financeiro where id=?",receiptId);
        var number=required(receipt,"id_tipo_documento")+" "+required(receipt,"serie")+"/"+required(receipt,"numero_documento");
        var lines=db.queryForList("""
                select l.*,p.id_documento_comercial from linha_documento_financeiro l
                join pendente p on p.id=l.id_pendente where l.id_documento_financeiro=? order by l.numero_linha,l.id
                """,receiptId);
        check(!lines.isEmpty(),number+": sem vínculo financeiro válido");
        check(evidence.verifiesReceipt(receiptId),number+": falta prova original válida da emissão ou vínculo");
        same(decimal(receipt,"valor_desconto_financeiro"),BigDecimal.ZERO,number+": desconto fora da cobertura");
        BigDecimal amount=decimal(receipt,"valor_pagamento_liquido");
        check(amount.signum()>0,number+": valor recebido inválido");
        same(decimal(receipt,"valor_pagamento_bruto"),amount,number+": total bruto divergente");
        var payment=node(payments,"Payment"); value(payment,"PaymentRefNo",number); value(payment,"ATCUD",required(receipt,"atcud"));
        value(payment,"TransactionDate",receipt.get("data_emissao")); value(payment,"PaymentType","RG");
        boolean voided="ANULADO".equals(entry.status());
        var audit=voided ? cancellation(receiptId,number,receipt) : null;
        var status=node(payment,"DocumentStatus"); value(status,"PaymentStatus",voided ? "A" : "N");
        value(status,"PaymentStatusDate",timestamp(voided ? audit : receipt,voided ? "data_hora" : "momento_emissao",installation,"PaymentStatusDate",number));
        value(status,"SourceID",required(voided ? audit : receipt,voided ? "utilizador_id" : "id_emissor")); value(status,"SourcePayment","P");
        value(payment,"SourceID",required(receipt,"id_emissor"));
        value(payment,"SystemEntryDate",timestamp(receipt,"momento_emissao",installation,"SystemEntryDate",number));
        value(payment,"CustomerID",required(receipt,"id_cliente"));
        BigDecimal allocated=BigDecimal.ZERO; int lineNumber=0; Set<Long> seen=new HashSet<>();
        for (var line:lines) {
            long invoiceId=id(line,"id_documento_comercial");
            check(seen.add(invoiceId),number+": factura duplicada no recibo");
            var matches=db.queryForList("select * from documento_comercial where id=?",invoiceId);
            check(matches.size()==1,number+": factura de origem em falta");
            var invoice=matches.get(0); var invoiceNumber=required(invoice,"numero_documento_completo");
            check(invoice.get("data_emissao") instanceof java.sql.Date && receipt.get("data_emissao") instanceof java.sql.Date
                    && !((java.sql.Date)invoice.get("data_emissao")).after((java.sql.Date)receipt.get("data_emissao")),
                    number+": data da factura posterior ao recibo: "+invoiceNumber);
            check(id(invoice,"id")==invoiceId && "EMITIDO".equals(invoice.get("estado")) && "FT".equals(invoice.get("tipo_documento_codigo_fiscal"))
                    && invoice.get("projection_external_type")==null && Objects.equals(receipt.get("id_cliente"),invoice.get("id_cliente"))
                    && "EUR".equals(line.get("id_moeda")) && "FT".equals(line.get("id_tipo_documento"))
                    && Objects.equals(line.get("numero_documento"),invoice.get("numero_documento"))
                    && Objects.equals(line.get("serie_documento"),invoice.get("serie"))
                    && Objects.equals(line.get("data_documento"),invoice.get("data_emissao")),number+": ligação à factura divergente: "+invoiceNumber);
            check(evidence.isOwnNormalVatInvoice(invoiceId),number+": origem ou regime não comprovados: "+invoiceNumber);
            var signature=evidence.signature(invoiceId,invoiceNumber);
            check(signature!=null && present(signature.hash()) && present(signature.keyVersion())
                    && !"0".equals(signature.hash()) && !"0".equals(signature.keyVersion())
                    && evidence.matchesHistoricalKeyVersion(invoiceId,invoiceNumber,signature.keyVersion())
                    && evidence.verifiesHash(invoiceId,invoiceNumber,signature),number+": assinatura da factura não comprovada: "+invoiceNumber);
            String customerId=required(invoice,"id_cliente");
            consistent(customers,customerId,new Customer(required(invoice,"cliente_nif"),required(invoice,"cliente_nome"),
                    address(invoice,"cliente_morada","cliente_morada1"),required(invoice,"cliente_localidade"),
                    required(invoice,"cliente_cod_postal"),required(invoice,"cliente_pais")),"CustomerID");
            same(decimal(line,"valor_documento"),decimal(invoice,"valor_total"),number+": valor da factura divergente");
            same(decimal(line,"valor_desconto_financeiro"),BigDecimal.ZERO,number+": desconto fora da cobertura");
            BigDecimal paid=decimal(line,"valor_pagamento_liquido"),before=decimal(line,"valor_pendente_antes"),after=decimal(line,"novo_valor_pendente");
            check(paid.signum()>0 && before.compareTo(paid)>=0 && before.compareTo(decimal(invoice,"valor_total"))<=0 && after.signum()>=0,number+": imputação inválida");
            same(decimal(line,"valor_pagamento_bruto"),paid,number+": imputação bruta divergente");
            same(before.subtract(paid),after,number+": saldo posterior divergente");
            if (verifiedHistories.add(invoiceId)) verifyReceiptHistory(invoiceId,invoiceNumber,decimal(invoice,"valor_total"),installation.end(),evidence);
            var paymentLine=node(payment,"Line"); value(paymentLine,"LineNumber",++lineNumber);
            var origin=node(paymentLine,"SourceDocumentID"); value(origin,"OriginatingON",invoiceNumber); value(origin,"InvoiceDate",invoice.get("data_emissao"));
            value(paymentLine,"CreditAmount",paid); allocated=allocated.add(paid); result.add(new ReceiptReconciliation(number,invoiceNumber,paid,entry.status()));
        }
        same(allocated,amount,number+": total das imputações divergente");
        var totals=node(payment,"DocumentTotals"); value(totals,"TaxPayable",BigDecimal.ZERO);
        value(totals,"NetTotal",amount); value(totals,"GrossTotal",amount);
        if (!voided) credit=credit.add(amount);
        }
        paymentCredit.setTextContent(credit.toPlainString()); return result;
    }

    private void verifyReceiptHistory(long invoiceId,String invoiceNumber,BigDecimal total,LocalDate end,Evidence evidence) {
        var history=db.queryForList("""
                select l.*,d.id as receipt_id,d.anulado,d.momento_emissao,d.id_tipo_documento as receipt_type,d.serie as receipt_serie,d.numero_documento as receipt_number from linha_documento_financeiro l
                join documento_financeiro d on d.id=l.id_documento_financeiro
                join pendente p on p.id=l.id_pendente where p.id_documento_comercial=? and d.data_emissao<=?
                order by d.id,l.numero_linha,l.id
                """,invoiceId,end);
        check(!history.isEmpty(),invoiceNumber+": histórico de recebimentos em falta");
        record Change(Timestamp at, boolean reversal, Map<String,Object> row) {}
        List<Change> events=new ArrayList<>();
        for (var row:history) {
            long receipt=id(row,"receipt_id");
            check(evidence.verifiesReceipt(receipt),
                    invoiceNumber+": histórico inválido ou sem prova do recibo "+receipt);
            check(row.get("momento_emissao") instanceof Timestamp,invoiceNumber+": data de emissão em falta no recibo "+receipt);
            events.add(new Change((Timestamp)row.get("momento_emissao"),false,row));
            if (Boolean.TRUE.equals(row.get("anulado"))) {
                String number=required(row,"receipt_type")+" "+required(row,"receipt_serie")+"/"+required(row,"receipt_number");
                var audit=cancellation(receipt,number,row);
                events.add(new Change((Timestamp)audit.get("data_hora"),true,row));
            } else check(Boolean.FALSE.equals(row.get("anulado")),invoiceNumber+": estado do recibo em falta");
        }
        events.sort(Comparator.comparing(Change::at));
        BigDecimal previous=total; Timestamp last=null;
        for (var event:events) {
            check(last==null || event.at().after(last),invoiceNumber+": ordem temporal de movimentos ambígua");
            last=event.at(); var row=event.row(); long receipt=id(row,"receipt_id");
            BigDecimal paid=decimal(row,"valor_pagamento_bruto"),before=decimal(row,"valor_pendente_antes"),after=decimal(row,"novo_valor_pendente");
            check(paid.signum()>0 && before.compareTo(paid)>=0 && after.signum()>=0,invoiceNumber+": imputação histórica inválida no recibo "+receipt);
            same(before.subtract(paid),after,invoiceNumber+": saldo histórico divergente no recibo "+receipt);
            if (event.reversal()) {
                same(after,previous,invoiceNumber+": saldo anterior ao estorno divergente no recibo "+receipt);
                previous=before;
            } else {
                same(before,previous,invoiceNumber+": sequência de saldos divergente no recibo "+receipt);
                previous=after;
            }
        }
    }

    private Map<String,Object> cancellation(long id,String number,Map<String,Object> receipt) {
        var events=db.queryForList("""
                select data_hora,utilizador_id,referencia from auditoria_evento
                where entidade_tipo='DOCUMENTO_FINANCEIRO' and entidade_id=?
                  and tipo_evento='DOCUMENTO_ANULADO' and resultado='SUCESSO'
                """,String.valueOf(id));
        check(events.size()==1,number+": prova da anulação ausente ou ambígua");
        var event=events.get(0);
        check(number.equals(event.get("referencia")),number+": referência da auditoria divergente");
        required(event,"utilizador_id");
        check(event.get("data_hora") instanceof Timestamp && receipt.get("momento_emissao") instanceof Timestamp
                && !((Timestamp)event.get("data_hora")).before((Timestamp)receipt.get("momento_emissao")),number+": data de anulação inválida");
        return event;
    }

    void addImmediatePayment(Element totals, Map<String,Object> invoice) {
        long invoiceId=id(invoice,"id");
        check("EMITIDO".equals(invoice.get("estado")) && Boolean.TRUE.equals(invoice.get("liquidado")),
                "FR: anulação ou quitação sem prova fora da cobertura");
        var rows=db.queryForList("""
            select f.received,f.payment_method,f.cliente_id,f.moeda_id,p.available,
                   (select count(*) from financial_component c where c.operation_id=f.operation_id
                    and c.kind='CASH_IN' and c.amount=f.received and not c.reversed) as cash_count,
                   (select count(*) from financial_allocation a where a.operation_id=f.operation_id
                    and a.position_id=f.position_id and a.effect='CONSUME' and a.amount=f.received) as allocation_count
            from financial_immediate_invoice f join financial_position p on p.id=f.position_id
            where f.document_id=?
            """,invoiceId);
        check(rows.size()==1,"FR: prova original da quitação em falta");
        var payment=rows.get(0);
        check(Objects.equals(payment.get("cliente_id"),invoice.get("id_cliente"))
                && "EUR".equals(payment.get("moeda_id"))
                && Objects.equals(payment.get("payment_method"),invoice.get("id_mpagamento"))
                && ((Number)payment.get("cash_count")).longValue()==1
                && ((Number)payment.get("allocation_count")).longValue()==1,
                "FR: prova de recebimento inconsistente");
        same(decimal(payment,"received"),decimal(invoice,"valor_total"),"FR: recebido não corresponde ao total");
        same(decimal(payment,"available"),BigDecimal.ZERO,"FR: saldo não é zero");
        String mechanism=switch(required(payment,"payment_method")) {
            case "CCD" -> "CC"; // Declared synthetic credit card.
            case "TFB" -> "TB"; // Declared synthetic bank transfer.
            default -> throw new Refusal("FR: modo de pagamento sem correspondência SAF-T comprovada");
        };
        var node=node(totals,"Payment"); value(node,"PaymentMechanism",mechanism);
        value(node,"PaymentAmount",decimal(payment,"received")); value(node,"PaymentDate",invoice.get("data_emissao"));
    }

    record Item(String family,long id,String code,String type,String currency,String status) {}

    static boolean isCovered(Item item, Installation installation, Evidence evidence) {
        return "commercial".equals(item.family()) && ("FT".equals(item.type()) || "FR".equals(item.type())) && "EUR".equals(item.currency())
                && item.type().equals(installation.enabledTypes().get(item.code())) && Set.of("EMITIDO","ANULADO").contains(item.status())
                || evidence.supportsFullReceipts() && "financial".equals(item.family()) && "RC".equals(item.code())
                && "EUR".equals(item.currency()) && Set.of("EMITIDO","ANULADO").contains(item.status());
    }

    private List<Item> inventory(LocalDate start, LocalDate end) {
        return db.query("""
                select 'commercial' as family,id,id_tipo_documento as code,
                    coalesce(projection_external_type,tipo_documento_codigo_fiscal) as fiscal_type,
                    moeda_codigo as currency,estado as status
                from documento_comercial where data_emissao between ? and ?
                    and (estado<>'RASCUNHO' or numero_documento is not null)
                union all
                select 'financial',id,id_tipo_documento,null,id_moeda,case when anulado then 'ANULADO' else 'EMITIDO' end
                from documento_financeiro where data_emissao between ? and ?
                order by family,id
                """,(rs,n) -> new Item(rs.getString(1),rs.getLong(2),rs.getString(3),rs.getString(4),
                rs.getString(5),rs.getString(6)),start,end,start,end);
    }

    private static void header(Element root, Installation i, Map<String,Object> issuer) {
        var h = node(root,"Header");
        value(h,"AuditFileVersion","1.04_01");
        value(h,"CompanyID",i.companyId());
        value(h,"TaxRegistrationNumber",required(issuer,"nif"));
        value(h,"TaxAccountingBasis","F");
        value(h,"CompanyName",required(issuer,"nome"));
        address(h,"CompanyAddress",address(issuer,"morada","morada1"),required(issuer,"localidade"),
                required(issuer,"id_codpostal"),required(issuer,"id_pais"));
        value(h,"FiscalYear",i.start().getYear());
        value(h,"StartDate",i.start());
        value(h,"EndDate",i.end());
        value(h,"CurrencyCode","EUR");
        value(h,"DateCreated",i.generated());
        value(h,"TaxEntity",i.taxEntity());
        value(h,"ProductCompanyTaxID",i.producerTaxId());
        check(i.certificate()>0,"Synthetic certificate assertion required");
        value(h,"SoftwareCertificateNumber",i.certificate());
        value(h,"ProductID",i.productId());
        value(h,"ProductVersion",i.version());
        value(h,"HeaderComment","SYNTHETIC TEST ONLY");
    }

    private static Element invoice(Element sales,Map<String,Object> r,Installation i,Signature s,String number,String customerId,String type) {
        boolean voided = "ANULADO".equals(r.get("estado"));
        check(voided == Boolean.TRUE.equals(r.get("anulado")),number + ": inconsistent document status");
        String systemEntry = timestamp(r,"momento_emissao",i,"SystemEntryDate",number);
        var inv = node(sales,"Invoice");
        value(inv,"InvoiceNo",number);
        value(inv,"ATCUD",required(r,"atcud"));
        var status = node(inv,"DocumentStatus");
        value(status,"InvoiceStatus",voided ? "A" : "N");
        value(status,"InvoiceStatusDate",timestamp(r,voided ? "data_hora_anulacao" : "momento_emissao",i,"InvoiceStatusDate",number));
        if (voided) value(status,"Reason",required(r,"motivo_anulacao"));
        value(status,"SourceID",required(r,voided ? "anulado_por_utilizador_id" : "id_emissor"));
        value(status,"SourceBilling","P");
        value(inv,"Hash",s.hash());
        value(inv,"HashControl",s.keyVersion());
        value(inv,"InvoiceDate",r.get("data_emissao"));
        value(inv,"InvoiceType",type);
        var regimes = node(inv,"SpecialRegimes");
        value(regimes,"SelfBillingIndicator",0);
        value(regimes,"CashVATSchemeIndicator",0);
        value(regimes,"ThirdPartiesBillingIndicator",0);
        value(inv,"SourceID",required(r,"id_emissor"));
        value(inv,"SystemEntryDate",systemEntry);
        value(inv,"CustomerID",customerId);
        return inv;
    }

    private record Customer(String nif,String name,String address,String city,String postal,String country) {}
    private record Product(String type,String description,String number) {}

    private static void writeLine(Element invoice,Map<String,Object> row,LineFacts facts,LocalDate taxPointDate,
                                  Map<String,Product> products,Map<String,BigDecimal> rates) {
        String code = required(row,"artigo_codigo");
        String description = required(row,"descricao");
        check("COMERCIAL".equals(row.get("tipo_linha")) && "NORMAL".equals(row.get("fiscal_tratamento_liquidacao")),
                "Unsupported fiscal line: " + row.get("id"));
        check(Set.of("P","S").contains(facts.productType()) && present(facts.productNumberCode()),
                "Product classification/number missing: " + code);
        String taxCode = switch (required(row,"tipo_taxa_iva_codigo")) {
            case "NORMAL" -> "NOR";
            case "INTERMEDIA" -> "INT";
            case "REDUZIDA" -> "RED";
            default -> throw new Refusal("Unsupported consolidated tax category: " + code);
        };
        check(taxCode.equals(facts.taxCode()),"TaxCode missing or inconsistent: " + code);
        var q = decimal(row,"quantidade");
        var net = decimal(row,"base_tributavel");
        var vat = decimal(row,"valor_imposto");
        var rate = decimal(row,"percentagem_iva");
        var discount = decimal(row,"valor_desconto").add(headerShare(facts));
        check(q.signum()>0 && net.signum()>=0 && rate.signum()>0 && discount.signum()>=0,"Invalid fiscal line amounts");
        same(net,decimal(row,"valor_bruto").subtract(discount),"Discount reconciliation: " + code);
        same(net.add(vat),decimal(row,"total_linha"),"Line gross reconciliation: " + code);
        same(vat,net.multiply(rate).movePointLeft(2).setScale(2,RoundingMode.HALF_UP),"VAT reconciliation: " + code);
        consistent(products,code,new Product(facts.productType(),description,facts.productNumberCode()),"ProductCode");
        consistent(rates,facts.taxCode(),rate.stripTrailingZeros(),"TaxCode");
        var line = node(invoice,"Line");
        value(line,"LineNumber",row.get("numero_linha"));
        value(line,"ProductCode",code);
        value(line,"ProductDescription",description);
        value(line,"Quantity",q);
        value(line,"UnitOfMeasure",required(row,"unidade"));
        value(line,"UnitPrice",unitPrice(net,q));
        value(line,"TaxPointDate",taxPointDate);
        value(line,"Description",description);
        value(line,"CreditAmount",net);
        var tax = node(line,"Tax");
        value(tax,"TaxType","IVA");
        value(tax,"TaxCountryRegion","PT");
        value(tax,"TaxCode",facts.taxCode());
        value(tax,"TaxPercentage",rate);
        if (discount.signum()>0) value(line,"SettlementAmount",discount);
    }

    private static LocalDate resolveTaxPointDate(Map<String,Object> invoice, Map<String,Object> line) {
        // The line query has no data_prestacao column until a line-level source is authorised.
        Object value = line.get("data_prestacao");
        if (value == null) value = invoice.get("data_prestacao");
        if (value == null) value = invoice.get("data_emissao");
        if (value == null || value instanceof LocalDate) return (LocalDate) value;
        if (value instanceof java.sql.Date date) return date.toLocalDate();
        throw new Refusal("TaxPointDate source has unexpected type " + value.getClass().getName()
                + " for invoice " + invoice.get("id") + ", line " + line.get("id"));
    }

    private static BigDecimal headerShare(LineFacts facts) {
        BigDecimal share = facts.headerDiscountShare();
        check(share == null || share.signum() >= 0,"Invalid header discount allocation");
        return share == null ? BigDecimal.ZERO : share;
    }

    private static BigDecimal unitPrice(BigDecimal net,BigDecimal quantity) {
        try {
            return net.divide(quantity).stripTrailingZeros();
        } catch (ArithmeticException periodic) {
            return net.divide(quantity,12,RoundingMode.HALF_UP).stripTrailingZeros();
        }
    }

    private static void masters(Element master,Map<String,Customer> customers,Map<String,Product> products,Map<String,BigDecimal> rates) {
        customers.forEach((id,c) -> {
            var e = node(master,"Customer");
            value(e,"CustomerID",id);
            value(e,"AccountID","Desconhecido");
            value(e,"CustomerTaxID",c.nif());
            value(e,"CompanyName",c.name());
            address(e,"BillingAddress",c.address(),c.city(),c.postal(),c.country());
            value(e,"SelfBillingIndicator",0);
        });
        products.forEach((code,p) -> {
            var e = node(master,"Product");
            value(e,"ProductType",p.type());
            value(e,"ProductCode",code);
            value(e,"ProductDescription",p.description());
            value(e,"ProductNumberCode",p.number());
        });
        if (!rates.isEmpty()) {
            var taxTable = node(master,"TaxTable");
            rates.forEach((code,rate) -> {
                var e = node(taxTable,"TaxTableEntry");
                value(e,"TaxType","IVA");
                value(e,"TaxCountryRegion","PT");
                value(e,"TaxCode",code);
                value(e,"Description","IVA " + code);
                value(e,"TaxPercentage",rate);
            });
        }
    }

    private static String address(Map<String,Object> row,String first,String second) {
        return required(row,first) + (row.get(second) instanceof String extra && present(extra) ? " " + extra : "");
    }

    private static void address(Element parent,String name,String detail,String city,String postal,String country) {
        var address = node(parent,name);
        value(address,"AddressDetail",detail);
        value(address,"City",city);
        value(address,"PostalCode",postal);
        value(address,"Country",country);
    }

    private static Document document() {
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to create fiscal document",e);
        }
    }

    private static byte[] serialize(Document xml) {
        try {
            var factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
            var output = new ByteArrayOutputStream();
            factory.newTransformer().transform(new DOMSource(xml),new StreamResult(output));
            return output.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize fiscal document",e);
        }
    }

    private static Element node(Element parent,String name) {
        var child = parent.getOwnerDocument().createElementNS(NAMESPACE,name);
        parent.appendChild(child);
        return child;
    }

    private static Element value(Element parent,String name,Object v) {
        check(v!=null && present(v.toString()),parent.getTagName() + "/" + name + ": source missing");
        var e=node(parent,name);
        e.setTextContent(v instanceof BigDecimal amount ? amount.toPlainString() : v.toString());
        return e;
    }

    private static long id(Map<String,Object> r,String field) { return ((Number)r.get(field)).longValue(); }
    private static BigDecimal decimal(Map<String,Object> r,String field) {
        if (r.get(field) instanceof BigDecimal d) return d;
        throw new Refusal(field + ": monetary source missing");
    }
    private static String required(Map<String,Object> r,String field) {
        var value = r.get(field);
        check(value!=null && present(value.toString()),field + ": source missing");
        return value.toString();
    }
    private static String timestamp(Map<String,Object> r,String field,Installation i,String xmlField,String number) {
        check(r.get(field) instanceof Timestamp,field + ": timestamp source missing");
        var local = ((Timestamp)r.get(field)).toInstant().atZone(i.zone()).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS);
        check(!local.toLocalDate().isAfter(i.generated()),number + ": " + xmlField + " after DateCreated");
        return java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").format(local);
    }
    private static <T> void consistent(Map<String,T> map,String key,T candidate,String field) {
        var previous=map.putIfAbsent(key,candidate);
        check(previous==null || previous.equals(candidate),field + " conflicts: " + key);
    }
    private static boolean present(String value) { return value!=null && !value.isBlank(); }
    private static void same(BigDecimal a,BigDecimal b,String message) { check(a.compareTo(b)==0,message); }
    private static void check(boolean ok,String message) { if (!ok) throw new Refusal(message); }
}
