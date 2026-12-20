package com.ar2lda.fac.financial;

import com.ar2lda.fac.controller.dto.*;
import com.ar2lda.fac.model.*;
import com.ar2lda.fac.repository.UtilizadorRepository;
import com.ar2lda.fac.service.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Real committed PostgreSQL operations; synthetic persisted FT fixtures, no mocks of JDBC/ledger. */
@SpringBootTest
class FinancialReceiptIntegrationTests {
    @Autowired FinancialReceiptIssuer issuer;
    @Autowired FinancialReceiptReversal reverser;
    @Autowired FinancialReceiptProjections projections;
    @Autowired FinancialQueries queries;
    @Autowired DocumentoFinanceiroService legacy;
    @Autowired DocumentoFinanceiroPdfService receiptPdf;
    @Autowired RecebimentoPorContaLedger onAccount;
    @Autowired DocumentoComercialService commercial;
    @Autowired JdbcTemplate db;
    @Autowired PendenteService pendenteService;
    @Autowired ListagensService listagensService;
    @Autowired ExtratoClienteService extratoClienteService;
    @Autowired com.ar2lda.fac.reporting.pendentes.PendentesPdfExporter pendentesPdf;
    @Autowired com.ar2lda.fac.reporting.pendentes.PendentesExcelExporter pendentesExcel;
    @Autowired com.ar2lda.fac.reporting.extrato.ExtratoClientePdfExporter extratoPdf;
    @Autowired com.ar2lda.fac.reporting.extrato.ExtratoClienteExcelExporter extratoExcel;
    @Autowired org.springframework.transaction.PlatformTransactionManager tx;
    @Autowired UtilizadorRepository users;
    @SpyBean FinancialCore core;
    @SpyBean AtcudService atcud;
    @SpyBean FiscalQrService qr;
    @SpyBean AuditoriaService audit;
    long client; String serie; long invoiceSequence;
    record Debt(long document,long pending,long position) {}
    static BigDecimal m(String value) { return new BigDecimal(value); }
    String key() { return UUID.randomUUID().toString(); }
    FinancialCore.Scope scope() { return new FinancialCore.Scope(1,client,"EUR"); }
    @BeforeEach void fixture() {
        db.update("insert into codpostal(id,nome) values('1000-020','Lisboa') on conflict do nothing");
        db.update("insert into transporte(id,nome) values('B1T','Teste') on conflict do nothing");
        db.update("insert into armazem(id,nome,morada,id_codpostal,localidade,id_pais) values('B1A','Teste','Rua','1000-020','Lisboa','PT') on conflict do nothing");
        db.update("insert into mpagamento(id,nome) values('B1P','Teste') on conflict do nothing");
        db.update("insert into empresa(id,nome,nif,morada,id_codpostal,localidade,id_pais,capital_social,matricula_registo_comercial,cae,descricao_cae,email) values(1,'Teste','500000000','Rua','1000-020','Lisboa','PT',0,'Registo','00000','Teste','b1@fac.test') on conflict do nothing");
        com.ar2lda.fac.testinfra.GovernedTypeFixtures.publishSynthetic(db);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('BFT','FT Teste',2,1,1,'FT','FT',9000001),('BRC','RC Teste',3,1,2,'RC',null,null) on conflict do nothing");
        ensureFixtureOperator("B1_EMISSOR","Teste","b1@fac.test");
        client=db.queryForObject("select nextval('cliente_id_seq')",Long.class);
        db.update("insert into cliente(id,nome,morada,id_codpostal,nif,id_moeda,id_riva,id_transporte,id_pais) values(?,'Teste','Rua','1000-020',?,'EUR','CON','B1T','PT')",client,Long.toString(900000000+client));
        serie=key().substring(0,8);
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('BRC',?,'Teste',0,'B1RC','2026-01-01'),('BFT',?,'Teste',0,'B1FT','2026-01-01')",serie,serie);
    }
    private void ensureFixtureOperator(String code,String name,String email) {
        if(users.findById(code).isPresent()) return;
        var user=new Utilizador(code,name,email,"$2a$10$123456789012345678901uZVXKMcIlbsK8PL5kN1l4I2zxIlW85ee",false);
        user.setPapel(com.ar2lda.fac.model.PapelUtilizador.OPERADOR);
        users.save(user);
    }
    Debt debt(String amount) { return debt(amount,true); }
    Debt debt(String amount,boolean originate) {
        long number=++invoiceSequence;
        long doc=db.queryForObject("""
            insert into documento_comercial(id_tipo_documento,serie,numero_documento,estado,data_emissao,id_cliente,
              id_armazem_carga,id_moeda,id_riva,id_ppagamento,id_transporte,cliente_nome,cliente_nif,cliente_morada,
              cliente_cod_postal,cliente_pais,data_carga,carga_nome,carga_morada,carga_cod_postal,carga_localidade,carga_pais,
              data_vencimento,valor_total,numero_documento_completo)
            values('BFT',?,?,'EMITIDO','2026-01-01',?,'B1A','EUR','CON','P30','B1T','Teste','999999990','Rua',
              '1000-020','PT','2026-01-01','Teste','Rua','1000-020','Lisboa','PT','2026-01-31',?,?) returning id
            """,Long.class,serie,number,client,m(amount),"BFT "+serie+"/"+number);
        long pending=db.queryForObject("""
            insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
            valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
            values(?,?,'BFT',?,?,?,?,'2026-01-01','2026-01-31','EUR') returning id
            """,Long.class,doc,client,number,serie,m(amount),m(amount));
        if(!originate) return new Debt(doc,pending,0);
        var p=core.create(scope(),"FT_ORIGIN:"+doc,FinancialCore.Nature.DEBT,"DOCUMENTO_COMERCIAL:"+doc,
                "BFT "+serie+"/"+number,m(amount),"B1_EMISSOR");
        db.update("insert into financial_document_origin(document_id,position_id) values(?,?)",doc,p.id());
        return new Debt(doc,pending,p.id());
    }
    DocumentoFinanceiroCreateDto request(LocalDate date,List<LinhaDocumentoFinanceiroCreateDto> lines) {
        return new DocumentoFinanceiroCreateDto("BRC",serie,date,client,"EUR","B1P",null,"B1_EMISSOR",null,lines);
    }
    LinhaDocumentoFinanceiroCreateDto line(Debt d,String amount) { return new LinhaDocumentoFinanceiroCreateDto(d.pending(),m(amount),m("0"),m("0")); }
    DocumentoFinanceiroCreateDto request(Debt d,String amount) { return request(LocalDate.of(2026,2,1),List.of(line(d,amount))); }
    long count(String table) { return db.queryForObject("select count(*) from "+table,Long.class); }
    long numerator() { return db.queryForObject("select numerador from serie where id_tipo_documento='BRC' and serie=?",Long.class,serie); }
    @Test void onAccountReceiptRecordsCashAndInitialApplicationTogether() {
        var d=debt("100",false);
        var dto=new DocumentoFinanceiroCreateDto("BRC",serie,LocalDate.of(2026,2,1),client,"EUR","B1P",null,
                "B1_EMISSOR",null,List.of(line(d,"100")),null,m("123"),true);
        var recibo=legacy.createIdempotent(UUID.randomUUID(),dto);
        assertThat(recibo.valorPagamentoLiquido()).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("0");
        assertThat(db.queryForObject("select valor from recebimento_por_conta where documento_financeiro_id=?",BigDecimal.class,recibo.id())).isEqualByComparingTo("23");
        byte[] receiptBytes=new org.springframework.transaction.support.TransactionTemplate(tx).execute(status -> receiptPdf.gerar(recibo.id()).content());
        try (var pdf=org.apache.pdfbox.Loader.loadPDF(receiptBytes)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("Recebido por conta", "23,00", "123,00", "100,00");
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
        var todo=new DocumentoFinanceiroCreateDto("BRC",serie,LocalDate.of(2026,2,1),client,"EUR","B1P",null,
                "B1_EMISSOR",null,List.of(),null,m("123"),true);
        var segundo=legacy.createIdempotent(UUID.randomUUID(),todo);
        assertThat(segundo.valorPagamentoLiquido()).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select valor from recebimento_por_conta where documento_financeiro_id=?",BigDecimal.class,segundo.id())).isEqualByComparingTo("123");
        var posterior=debt("123",false);
        var pedido=UUID.randomUUID();
        assertThat(onAccount.aplicar(pedido,segundo.id(),posterior.pending(),m("123"),"B1_EMISSOR")).isEqualByComparingTo("123");
        assertThat(onAccount.aplicar(pedido,segundo.id(),posterior.pending(),m("123"),"B1_EMISSOR")).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,posterior.pending())).isEqualByComparingTo("0");
        assertThat(db.queryForObject("select count(*) from recebimento_por_conta_aplicacao where documento_financeiro_id=?",Long.class,segundo.id())).isEqualTo(1);
        var conta=pendenteService.diagnosticoContaCorrenteCliente(client);
        assertThat(conta.totais()).anySatisfy(t -> {
            assertThat(t.creditoDisponivel()).isEqualByComparingTo("23");
            assertThat(t.valorPendente()).isEqualByComparingTo("0");
            assertThat(t.saldoLiquido()).isEqualByComparingTo("-23");
        });
        var extracto=extratoClienteService.getExtrato(client,LocalDate.of(2026,1,1),LocalDate.of(2026,12,31));
        assertThat(extracto.moedas().getFirst().movimentos()).filteredOn(m -> "FINANCEIRO".equals(m.origem()) && m.id().equals(segundo.id())).hasSize(1);
        assertThat(conta.documentos()).filteredOn(x -> x.pendenteId().equals(posterior.pending()))
                .singleElement().satisfies(x -> {
                    assertThat(x.valorRecebidoAtivo()).isEqualByComparingTo("123");
                    assertThat(x.movimentos()).singleElement().satisfies(m -> assertThat(m.documentoFinanceiroId()).isEqualTo(segundo.id()));
                });
        var terceira=debt("10",false);
        assertThatThrownBy(() -> onAccount.aplicar(UUID.randomUUID(),segundo.id(),terceira.pending(),m("1"),"B1_EMISSOR")).isInstanceOf(com.ar2lda.fac.exception.BadRequestException.class);
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,terceira.pending())).isEqualByComparingTo("10");
    }

    @Test void onAccountConcurrentApplicationsCannotSpendSameCashTwice() throws Exception {
        var dto=new DocumentoFinanceiroCreateDto("BRC",serie,LocalDate.of(2026,2,1),client,"EUR","B1P",null,
                "B1_EMISSOR",null,List.of(),null,m("123"),true);
        var recibo=legacy.createIdempotent(UUID.randomUUID(),dto);
        var first=debt("80",false); var second=debt("80",false);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            var a=pool.submit(() -> { start.await(); try { onAccount.aplicar(UUID.randomUUID(),recibo.id(),first.pending(),m("80"),"B1_EMISSOR"); return true; } catch (RuntimeException ex) { return false; } });
            var b=pool.submit(() -> { start.await(); try { onAccount.aplicar(UUID.randomUUID(),recibo.id(),second.pending(),m("80"),"B1_EMISSOR"); return true; } catch (RuntimeException ex) { return false; } });
            start.countDown();assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        } finally { pool.shutdownNow(); }
        assertThat(db.queryForObject("select count(*) from recebimento_por_conta_aplicacao where documento_financeiro_id=?",Long.class,recibo.id())).isEqualTo(1);
        assertThat(db.queryForObject("select sum(valor) from recebimento_por_conta_aplicacao where documento_financeiro_id=?",BigDecimal.class,recibo.id())).isEqualByComparingTo("80");
        assertThat(db.queryForObject("select sum(valor_pendente) from pendente where id in (?,?)",BigDecimal.class,first.pending(),second.pending())).isEqualByComparingTo("80");
    }

    @Test void onAccountReceiptFailureRollsBackCreditAndReceipt() {
        var dto=new DocumentoFinanceiroCreateDto("BRC",serie,LocalDate.of(2026,2,1),client,"EUR","B1P",null,
                "B1_EMISSOR",null,List.of(),null,m("123"),true);
        long receipts=count("documento_financeiro"),credits=count("recebimento_por_conta");
        doThrow(new IllegalStateException("falha sintética de auditoria"))
                .when(audit).registarComo(any(),anyString(),anyLong(),any(),any(),anyString(),anyString(),anyString());
        try { assertThatThrownBy(() -> legacy.createIdempotent(UUID.randomUUID(),dto)).hasMessageContaining("falha sintética"); }
        finally { reset(audit); }
        assertThat(count("documento_financeiro")).isEqualTo(receipts);
        assertThat(count("recebimento_por_conta")).isEqualTo(credits);
    }

    @Test void legacyReceiptSameRequestConcurrentReplayAndRollback() throws Exception {
        var d=debt("123",false); var dto=request(d,"50"); var requestId=UUID.randomUUID();
        long before=count("documento_financeiro");
        doThrow(new IllegalStateException("falha antes de confirmar"))
                .when(audit).registarComo(any(),anyString(),anyLong(),any(),any(),anyString(),anyString(),anyString());
        try { assertThatThrownBy(()->legacy.createIdempotent(requestId,dto)).hasMessageContaining("falha antes de confirmar"); }
        finally { reset(audit); }
        assertThat(count("documento_financeiro")).isEqualTo(before);
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("123");
        var pool=Executors.newFixedThreadPool(2);var inicio=new CountDownLatch(1);
        try {
            Callable<DocumentoFinanceiroDto> action=()-> { inicio.await(); return legacy.createIdempotent(requestId,dto); };
            var a=pool.submit(action);var b=pool.submit(action);inicio.countDown();
            assertThat(a.get(15,TimeUnit.SECONDS).id()).isEqualTo(b.get(15,TimeUnit.SECONDS).id());
        } finally {pool.shutdownNow();}
        assertThat(count("documento_financeiro")).isEqualTo(before+1);
        assertThat(db.queryForObject("select count(*) from recibo_pedido_idempotente where id=?",Long.class,requestId)).isEqualTo(1);
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("73");
        assertThatThrownBy(()->legacy.createIdempotent(requestId,request(d,"20")))
                .isInstanceOf(com.ar2lda.fac.exception.ConflictException.class);
        assertThat(count("documento_financeiro")).isEqualTo(before+1);
    }

    @Test void receiptRequestLookupDistinguishesConfirmedOtherAndUnregistered() {
        var d=debt("100",false); var id=UUID.randomUUID();
        var original=request(d,"30"); var receipt=legacy.createIdempotent(id,original);
        var same=legacy.consultarPedido(id,original);
        assertThat(same.estado()).isEqualTo("CONFIRMADO"); assertThat(same.recibo().id()).isEqualTo(receipt.id());
        var other=legacy.consultarPedido(id,request(d,"20"));
        assertThat(other.estado()).isEqualTo("OUTRO_PEDIDO"); assertThat(other.recibo().id()).isEqualTo(receipt.id());
        var missingId=UUID.randomUUID(); var missing=legacy.consultarPedido(missingId,original);
        assertThat(missing.estado()).isEqualTo("NAO_REGISTADO"); assertThat(missing.recibo()).isNull();
        assertThatThrownBy(()->legacy.createIdempotent(missingId,original)).hasMessageContaining("encerrado sem emissão");
        assertThatThrownBy(()->db.update("delete from recibo_pedido_encerrado where id=?",missingId)).hasStackTraceContaining("imutável");
        assertThat(db.queryForObject("select count(*) from recibo_pedido_idempotente where id in (?,?)",Long.class,id,missingId)).isEqualTo(1);
        ensureFixtureOperator("B1_OTHER","Outro","b1-other@fac.test");
        var actor=new DocumentoFinanceiroCreateDto("BRC",serie,original.dataEmissao(),client,"EUR","B1P",null,"B1_OTHER",null,original.linhas());
        var denied=legacy.consultarPedido(id,actor);
        assertThat(denied.estado()).isEqualTo("INDETERMINADO"); assertThat(denied.recibo()).isNull();
    }

    @Test void lateReceiptRetryCannotRaceAnUnregisteredRequestClosure() throws Exception {
        var d=debt("100",false); var id=UUID.randomUUID(); var dto=request(d,"30");
        var start=new CountDownLatch(1); var pool=Executors.newFixedThreadPool(2);
        try {
            var lookup=pool.submit(()->{start.await(); return legacy.consultarPedido(id,dto).estado();});
            var issue=pool.submit(()->{start.await(); try { legacy.createIdempotent(id,dto); return "CRIADO"; }
                catch (com.ar2lda.fac.exception.ConflictException rejected) { return "ENCERRADO"; }});
            start.countDown(); String state=lookup.get(20,TimeUnit.SECONDS), emission=issue.get(20,TimeUnit.SECONDS);
            assertThat((state.equals("CONFIRMADO") && emission.equals("CRIADO")) ||
                    (state.equals("NAO_REGISTADO") && emission.equals("ENCERRADO"))).isTrue();
            long docs=db.queryForObject("select count(*) from recibo_pedido_idempotente where id=?",Long.class,id);
            long fences=db.queryForObject("select count(*) from recibo_pedido_encerrado where id=?",Long.class,id);
            assertThat(docs+fences).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }

    @Test void partialMultipleSuccessiveReceiptsAndDocumentaryEffect() {
        var a=debt("100");var b=debt("50");
        var receipt=issuer.issue(key(),request(LocalDate.of(2026,2,1),List.of(line(b,"20"),line(a,"30"))));
        assertThat(receipt.valorPagamentoLiquido()).isEqualByComparingTo("50");
        assertThat(receipt.atcud()).isEqualTo("B1RC-1");
        assertThat(receipt.linhas()).extracting(LinhaDocumentoFinanceiroDto::pendenteId).containsExactly(b.pending(),a.pending());
        assertThat(queries.position(scope(),a.position()).residual()).isEqualByComparingTo("70");
        assertThat(queries.position(scope(),b.position()).residual()).isEqualByComparingTo("30");
        long op=db.queryForObject("select operation_id from financial_receipt where document_id=?",Long.class,receipt.id());
        assertThat(db.queryForObject("select count(*) from financial_receipt_line l join linha_documento_financeiro d on d.id=l.line_id where d.id_documento_financeiro=?",Long.class,receipt.id())).isEqualTo(2);
        assertThat(db.queryForObject("select created_at from financial_operation where id=?",java.sql.Timestamp.class,op)).isNotNull();
        assertThat(queries.operation(scope(),op).financialEffectDate()).contains(receipt.dataEmissao());
        assertThat(queries.operation(scope(),op).financialDocument().orElseThrow().documentId()).isEqualTo(receipt.id());
        issuer.issue(key(),request(a,"70"));
        assertThat(queries.position(scope(),a.position()).residual()).isZero();
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,a.pending())).isEqualByComparingTo("100");
        var page=projections.debts(scope(),FinancialQueries.Selection.ALL,0,500);
        assertThat(page.items().stream().map(PendenteDto::valorPendente).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(projections.totals(scope()).openDebt());
        assertThat(projections.debts(scope(),FinancialQueries.Selection.OPEN,0,1).total()).isEqualTo(1);
        assertThat(projections.inspectCutover().operationalActivationPermitted()).isFalse();
        // Linked receipt cancellation cannot run the legacy snapshot-restoration path.
        assertThatThrownBy(()->db.update("update documento_financeiro set anulado=true where id=?",receipt.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->core.reverse(scope(),key(),op,"Unapproved reversal","B1_EMISSOR")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update linha_documento_financeiro set valor_pagamento_bruto=1 where id=?",receipt.linhas().getFirst().id())).isInstanceOf(RuntimeException.class);
    }
    @Test void requestReplayDifferentPayloadContextAndUniqueBindings() {
        var d=debt("100");String k=key();var first=issuer.issue(k,request(d,"10"));
        assertThat(issuer.issue(k,request(d,"10.000000")).id()).isEqualTo(first.id());
        assertThat(numerator()).isEqualTo(1);
        assertThatThrownBy(()->issuer.issue(k,request(d,"11"))).isInstanceOf(RuntimeException.class);
        var dto=request(d,"10");
        var other=new DocumentoFinanceiroCreateDto(dto.tipoDocumentoId(),dto.serie(),dto.dataEmissao(),client+10000,dto.moedaId(),dto.mPagamentoId(),null,dto.emissorId(),null,dto.linhas());
        assertThatThrownBy(()->issuer.issue(k,other)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("insert into financial_receipt select document_id,operation_id,empresa_id,cliente_id,moeda_id,'other',request_payload from financial_receipt where document_id=?",first.id())).isInstanceOf(RuntimeException.class);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("90");
    }
    List<Object> concurrent(Callable<?> one,Callable<?> two) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var barrier=new CyclicBarrier(2);
        try {var futures=new ArrayList<Future<Object>>();for(var action:List.of(one,two)) futures.add(pool.submit(()->{barrier.await(10,TimeUnit.SECONDS);try{return action.call();}catch(Exception e){return e;}}));
            var result=new ArrayList<Object>();for(var f:futures) result.add(f.get(30,TimeUnit.SECONDS));return result;
        } finally {pool.shutdownNow();}
    }
    @Test void concurrentSameRequestCreatesOneReceipt() throws Exception {
        var d=debt("100");String k=key();var dto=request(d,"40");var results=concurrent(()->issuer.issue(k,dto),()->issuer.issue(k,dto));
        assertThat(results).allMatch(DocumentoFinanceiroDto.class::isInstance);
        assertThat(((DocumentoFinanceiroDto)results.getFirst()).id()).isEqualTo(((DocumentoFinanceiroDto)results.get(1)).id());
        assertThat(numerator()).isEqualTo(1);assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("60");
    }
    @Test void concurrentDifferentSeriesCannotOverconsume() throws Exception {
        var d=debt("100");var e=debt("100");String another=key().substring(0,8);
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at) values('BRC',?,'Teste',0,'B1RC')",another);
        var dto=request(LocalDate.of(2026,2,1),List.of(line(d,"70"),line(e,"70")));
        var second=new DocumentoFinanceiroCreateDto("BRC",another,dto.dataEmissao(),client,"EUR","B1P",null,"B1_EMISSOR",null,List.of(line(e,"70"),line(d,"70")));
        var results=concurrent(()->issuer.issue(key(),dto),()->issuer.issue(key(),second));
        assertThat(results.stream().filter(DocumentoFinanceiroDto.class::isInstance).count()).isEqualTo(1);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("30");
        assertThat(queries.position(scope(),e.position()).residual()).isEqualByComparingTo("30");
    }
    @Test void excessCentsDiscountDuplicatesAndIsolationAreRejectedWithoutNumber() {
        var d=debt("10");
        for(var amount:List.of("10.01","0.001")) assertThatThrownBy(()->issuer.issue(key(),request(d,amount))).isInstanceOf(RuntimeException.class);
        for(var discounted:List.of(new LinhaDocumentoFinanceiroCreateDto(d.pending(),m("1"),m("1"),m("0")),new LinhaDocumentoFinanceiroCreateDto(d.pending(),m("1"),m("0"),m("0.01"))))
            assertThatThrownBy(()->issuer.issue(key(),request(LocalDate.of(2026,2,1),List.of(discounted)))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->issuer.issue(key(),request(LocalDate.of(2026,2,1),List.of(line(d,"1"),line(d,"1"))))).isInstanceOf(RuntimeException.class);
        var dto=request(d,"1");var wrong=new DocumentoFinanceiroCreateDto("BRC",serie,dto.dataEmissao(),client+100000,"EUR","B1P",null,"B1_EMISSOR",null,dto.linhas());
        assertThatThrownBy(()->issuer.issue(key(),wrong)).isInstanceOf(RuntimeException.class);
        assertThat(projections.debts(new FinancialCore.Scope(1,client+100000,"EUR"),FinancialQueries.Selection.ALL,0,500).items()).isEmpty();
        assertThat(numerator()).isZero();assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }
    @Test void protectedSeriesChronologyRollsBackReservation() {
        var d=debt("10");issuer.issue(key(),request(LocalDate.of(2026,3,1),List.of(line(d,"1"))));
        assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isEqualTo(1);assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("9");
    }
    @Test void failureAfterNumberRestoresNumeratorAndLeavesNoReceipt() {
        var d=debt("10");long docs=count("documento_financeiro"),ops=count("financial_operation");
        doThrow(new IllegalStateException("after number")).when(atcud).gerar(anyString(),anyLong());
        assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isZero();assertThat(count("documento_financeiro")).isEqualTo(docs);assertThat(count("financial_operation")).isEqualTo(ops);
    }
    @Test void failureAfterActualSettlementRollsBackDocumentLedgerAndRetry() {
        var d=debt("10");String k=key();long docs=count("documento_financeiro"),ops=count("financial_operation"),allocs=count("financial_allocation");
        doAnswer(invocation->{invocation.callRealMethod();throw new IllegalStateException("after real SETTLE");}).when(core).settle(any(),anyString(),any(),anyString());
        assertThatThrownBy(()->issuer.issue(k,request(d,"1"))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isZero();assertThat(count("documento_financeiro")).isEqualTo(docs);assertThat(count("financial_operation")).isEqualTo(ops);assertThat(count("financial_allocation")).isEqualTo(allocs);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
        doCallRealMethod().when(core).settle(any(),anyString(),any(),anyString());
        assertThat(issuer.issue(k,request(d,"1")).numeroDocumento()).isEqualTo(1);
    }
    @Test void failureDuringQrRollsBackLinesAndBalances() {
        var d=debt("10");long links=count("financial_receipt"),lines=count("linha_documento_financeiro");
        doThrow(new IllegalStateException("QR failure")).when(qr).buildDocumentoFinanceiro(any());
        assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class);
        assertThat(count("financial_receipt")).isEqualTo(links);assertThat(count("linha_documento_financeiro")).isEqualTo(lines);
        assertThat(numerator()).isZero();assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }
    @Test void unreconciledLegacyReceiptIsBlockedAndLegacyCancellationStillWorks() {
        var d=debt("100");var old=legacy.create(request(d,"40"));
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("60");
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
        assertThatThrownBy(()->issuer.issue(key(),request(d,"10"))).isInstanceOf(RuntimeException.class).hasMessageContaining("legacy");
        assertThat(projections.inspectCutover().activeLegacyReceipts()).isGreaterThan(0);
        legacy.anular(old.id());
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("100");
        assertThat(issuer.issue(key(),request(d,"10")).valorPagamentoLiquido()).isEqualByComparingTo("10");
    }
    @Test void missingOriginIsNeverImportedByReceiptReadOrWrite() {
        var d=debt("10",false);long positions=count("financial_position");
        assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class).hasMessageContaining("no FinancialCore origin");
        assertThat(count("financial_position")).isEqualTo(positions);
        assertThat(projections.inspectCutover().missingOrigins()).isGreaterThan(0);
        assertThat(projections.debts(scope(),FinancialQueries.Selection.ALL,0,500).items()).isEmpty();
    }
    @Test void existingOtherCustomerAndActorCannotReuseRequestContext() {
        var d=debt("10");String k=key();issuer.issue(k,request(d,"1"));
        ensureFixtureOperator("B1_OTHER","Outro","b1-other@fac.test");
        var req=request(d,"1");var actor=new DocumentoFinanceiroCreateDto("BRC",serie,req.dataEmissao(),client,"EUR","B1P",null,"B1_OTHER",null,req.linhas());
        assertThatThrownBy(()->issuer.issue(k,actor)).isInstanceOf(RuntimeException.class).hasMessageContaining("context");
        long other=db.queryForObject("insert into cliente(nome,morada,id_codpostal,nif,id_moeda,id_riva,id_transporte,id_pais) values('Outro','Rua','1000-020',?,'EUR','CON','B1T','PT') returning id",Long.class,key().substring(0,20));
        var wrong=new DocumentoFinanceiroCreateDto("BRC",serie,req.dataEmissao(),other,"EUR","B1P",null,"B1_EMISSOR",null,req.linhas());
        assertThatThrownBy(()->issuer.issue(key(),wrong)).isInstanceOf(RuntimeException.class).hasMessageContaining("scope");
        assertThat(numerator()).isEqualTo(1);
    }
    @Test void failureAfterBindingsAndAuditRollsBackEverything() {
        var d=debt("10");long trace=count("financial_receipt_line"),links=count("financial_receipt"),events=count("auditoria_evento");
        doThrow(new IllegalStateException("audit failure")).when(audit).registarComo(any(),anyString(),anyLong(),any(),any(),anyString(),anyString(),anyString());
        assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class);
        assertThat(count("financial_receipt_line")).isEqualTo(trace);assertThat(count("financial_receipt")).isEqualTo(links);
        assertThat(count("auditoria_evento")).isEqualTo(events);assertThat(numerator()).isZero();
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }

    @Test void immediateConstraintsCannotPermitLateUnlinkedLineInSameTransaction() {
        var d=debt("10");long receipts=count("financial_receipt");
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            var receipt=issuer.issue(key(),request(d,"1"));
            db.execute("set constraints all immediate");
            db.update("""
                insert into linha_documento_financeiro(id_documento_financeiro,numero_linha,id_pendente,
                  valor_pendente_antes,valor_pagamento_bruto,valor_desconto_financeiro,valor_pagamento_liquido,
                  data_documento,data_vencimento,id_tipo_documento,numero_documento,serie_documento,valor_documento,
                  desconto_percentual,novo_valor_pendente,id_moeda)
                select id_documento_financeiro,numero_linha+1,id_pendente,valor_pendente_antes,valor_pagamento_bruto,
                  valor_desconto_financeiro,valor_pagamento_liquido,data_documento,data_vencimento,id_tipo_documento,
                  numero_documento,serie_documento,valor_documento,desconto_percentual,novo_valor_pendente,id_moeda
                from linha_documento_financeiro where id=?
                """,receipt.linhas().getFirst().id());
            return null;
        })).isInstanceOf(RuntimeException.class);
        assertThat(count("financial_receipt")).isEqualTo(receipts);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }
    @Test void requestObservationsAreImmutableButPrintMarkerRemainsMutable() {
        var d=debt("10");var receipt=issuer.issue(key(),request(d,"1"));
        assertThatThrownBy(()->db.update("update documento_financeiro set observacoes='tampered' where id=?",receipt.id())).isInstanceOf(RuntimeException.class);
        db.update("update documento_financeiro set impresso=true where id=?",receipt.id());
        assertThat(db.queryForObject("select impresso from documento_financeiro where id=?",Boolean.class,receipt.id())).isTrue();
    }

    @Test void financialDebtLinkDoesNotAuthoriseOtherDocumentTypes() {
        var d=debt("10");
        // Deliberate inconsistent-history fixture must never escape this negative test.
        new org.springframework.transaction.support.TransactionTemplate(tx).executeWithoutResult(status->{
            db.update("update documento_comercial set tipo_documento_codigo_fiscal='ND' where id=?",d.document());
            assertThatThrownBy(()->issuer.issue(key(),request(d,"1"))).isInstanceOf(RuntimeException.class).hasMessageContaining("Only FT");
            status.setRollbackOnly();
        });
        assertThat(numerator()).isZero();assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }


    void verifyConstraintTiming(int mode) {
        if(mode>0) db.execute("set constraints all immediate");
        if(mode==2) db.execute("set constraints all deferred");
    }
    void assertSealedRollback(Debt d,int mode,java.util.function.LongConsumer append) {
        String[] tables={"documento_financeiro","linha_documento_financeiro","financial_operation",
            "financial_allocation","financial_component","financial_receipt","financial_receipt_line","auditoria_evento"};
        long[] before=Arrays.stream(tables).mapToLong(this::count).toArray();
        long number=numerator();var residual=queries.position(scope(),d.position()).residual();
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            var receipt=issuer.issue(key(),request(d,"10"));
            long op=db.queryForObject("select operation_id from financial_receipt where document_id=?",Long.class,receipt.id());
            verifyConstraintTiming(mode);append.accept(op);return null;
        })).isInstanceOf(RuntimeException.class).rootCause().hasMessageContaining("Cannot append to a receipt-bound financial operation").hasMessageContaining("financial_receipt_entry_guard()");
        for(int i=0;i<tables.length;i++) assertThat(count(tables[i])).as(tables[i]).isEqualTo(before[i]);
        assertThat(numerator()).isEqualTo(number);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo(residual);
    }
    @Test void consumedDeferredChecksCannotPermitForbiddenBalancedPair() {
        var d=debt("20");
        assertSealedRollback(d,2,op->db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_OUT',1),(?,'DISCOUNT',1)",op,op));
    }
    @Test void cashOutAfterReceiptBindingIsAlwaysRejected() {
        var d=debt("20");
        for(int mode=0;mode<3;mode++) assertSealedRollback(d,mode,op->db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_OUT',1)",op));
    }
    @Test void discountAfterReceiptBindingIsAlwaysRejected() {
        var d=debt("20");
        for(int mode=0;mode<3;mode++) assertSealedRollback(d,mode,op->db.update("insert into financial_component(operation_id,kind,amount) values(?,'DISCOUNT',1)",op));
    }
    @Test void incompatibleAllocationAfterReceiptBindingIsAlwaysRejected() {
        var d=debt("20");var other=debt("20");
        for(int mode=0;mode<3;mode++) assertSealedRollback(d,mode,op->db.update("""
            insert into financial_allocation(operation_id,position_id,empresa_id,cliente_id,moeda_id,amount,effect)
            values(?,?,1,?,'EUR',1,'CONSUME')
            """,op,other.position(),client));
        assertThat(queries.position(scope(),other.position()).residual()).isEqualByComparingTo("20");
    }
    @Test void validReceiptCommitsAfterImmediateAndDeferredChecks() {
        var d=debt("20");
        long op=new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            var receipt=issuer.issue(key(),request(d,"10"));verifyConstraintTiming(2);
            return db.queryForObject("select operation_id from financial_receipt where document_id=?",Long.class,receipt.id());
        });
        assertThat(db.queryForList("select kind from financial_component where operation_id=?",String.class,op)).containsExactly("CASH_IN");
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }
    @Test void genericSettlementStillPermitsBalancedComponentsWithinCreatingTransaction() {
        var d=debt("20");
        long op=new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            long id=core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR");
            verifyConstraintTiming(2);
            db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_OUT',1),(?,'DISCOUNT',1)",id,id);
            return id;
        });
        assertThat(db.queryForList("select kind from financial_component where operation_id=? order by kind",String.class,op)).containsExactly("CASH_IN","CASH_OUT","DISCOUNT");
        assertThat(db.queryForObject("select count(*) from financial_receipt where operation_id=?",Long.class,op)).isZero();
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("10");
    }
    @Test void forbiddenComponentsBeforeReceiptBindingStillFailDeferredValidation() {
        var d=debt("20");long receipts=count("financial_receipt"),number=numerator();
        doAnswer(invocation->{
            long op=(Long)invocation.callRealMethod();
            db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_OUT',1),(?,'DISCOUNT',1)",op,op);
            return op;
        }).when(core).settle(any(),anyString(),any(),anyString());
        assertThatThrownBy(()->issuer.issue(key(),request(d,"10"))).isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incomplete financial receipt");
        assertThat(count("financial_receipt")).isEqualTo(receipts);assertThat(numerator()).isEqualTo(number);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("20");
    }

    @Test void coreThenLegacyIsRejectedBeforeNumberAndReplaySurvives() {
        var d=debt("100");String k=key();var receipt=issuer.issue(k,request(d,"30"));
        long docs=count("documento_financeiro");
        assertThatThrownBy(()->legacy.create(request(d,"10"))).isInstanceOf(RuntimeException.class).hasMessageContaining("active FinancialCore");
        assertThat(numerator()).isEqualTo(1);assertThat(count("documento_financeiro")).isEqualTo(docs);
        assertThat(issuer.issue(k,request(d,"30")).id()).isEqualTo(receipt.id());
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
    }
    @Test void legacyThenCoreIsRejectedBeforeNumberWithoutInferringOwnershipFromOrigin() {
        var d=debt("100");legacy.create(request(d,"30"));long docs=count("documento_financeiro");
        assertThatThrownBy(()->issuer.issue(key(),request(d,"10"))).isInstanceOf(RuntimeException.class).hasMessageContaining("legacy");
        assertThat(numerator()).isEqualTo(1);assertThat(count("documento_financeiro")).isEqualTo(docs);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
    }
    @Test void crossCircuitConcurrentReceiptsCommitExactlyOne() throws Exception {
        var d=debt("100");String another=key().substring(0,8);
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at) values('BRC',?,'Teste',0,'B1RC')",another);
        var dto=request(d,"30");var old=new DocumentoFinanceiroCreateDto("BRC",another,dto.dataEmissao(),client,"EUR","B1P",null,"B1_EMISSOR",null,dto.linhas());
        var results=concurrent(()->issuer.issue(key(),dto),()->legacy.create(old));
        assertThat(results.stream().filter(DocumentoFinanceiroDto.class::isInstance).count()).isEqualTo(1);
        assertThat(results.stream().filter(RuntimeException.class::isInstance).count()).isEqualTo(1);
        assertThat(db.queryForObject("select sum(numerador) from serie where id_tipo_documento='BRC' and serie in (?,?)",Long.class,serie,another)).isEqualTo(1);
    }
    @Test void oppositeDebtOrdersAcrossCircuitsCannotCommitBoth() throws Exception {
        var d=debt("100");var e=debt("100");String another=key().substring(0,8);
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at) values('BRC',?,'Teste',0,'B1RC')",another);
        var dto=request(LocalDate.of(2026,2,1),List.of(line(d,"20"),line(e,"30")));
        var old=new DocumentoFinanceiroCreateDto("BRC",another,dto.dataEmissao(),client,"EUR","B1P",null,"B1_EMISSOR",null,List.of(line(e,"30"),line(d,"20")));
        var results=concurrent(()->issuer.issue(key(),dto),()->legacy.create(old));
        assertThat(results.stream().filter(DocumentoFinanceiroDto.class::isInstance).count()).isEqualTo(1);
        assertThat(results.stream().filter(RuntimeException.class::isInstance).count()).isEqualTo(1);
        assertThat(results.toString()).doesNotContain("deadlock detected");
    }
    void insertRawLegacyLine(long parent,long sourceLine) {
        db.update("""
            insert into linha_documento_financeiro(id_documento_financeiro,numero_linha,id_pendente,
              valor_pendente_antes,valor_pagamento_bruto,valor_desconto_financeiro,valor_pagamento_liquido,
              data_documento,data_vencimento,id_tipo_documento,numero_documento,serie_documento,valor_documento,
              desconto_percentual,novo_valor_pendente,id_moeda)
            select ?,2,id_pendente,valor_pendente_antes,valor_pagamento_bruto,valor_desconto_financeiro,
              valor_pagamento_liquido,data_documento,data_vencimento,id_tipo_documento,numero_documento,
              serie_documento,valor_documento,desconto_percentual,novo_valor_pendente,id_moeda
            from linha_documento_financeiro where id=?
            """,parent,sourceLine);
    }
    @Test void rawLegacyInsertionCannotBypassEitherConstraintMode() {
        var d=debt("100");var e=debt("100");var old=legacy.create(request(e,"10"));var receipt=issuer.issue(key(),request(d,"10"));
        long lines=count("linha_documento_financeiro");
        for(int mode=0;mode<3;mode++) {
            final int timing=mode;
            assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                verifyConstraintTiming(timing);insertRawLegacyLine(old.id(),receipt.linhas().getFirst().id());return null;
            })).isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
            assertThat(count("linha_documento_financeiro")).isEqualTo(lines);
        }
    }
    @Test void rawCoreConsumptionAfterLegacyRollsBackAllLedgerWrites() {
        var d=debt("100");legacy.create(request(d,"10"));
        long ops=count("financial_operation"),allocs=count("financial_allocation"),components=count("financial_component");
        assertThatThrownBy(()->core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR"))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
        assertThat(count("financial_operation")).isEqualTo(ops);assertThat(count("financial_allocation")).isEqualTo(allocs);assertThat(count("financial_component")).isEqualTo(components);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
    }
    @Test void rawLegacyLineReassignmentIsRejected() {
        var d=debt("100");var e=debt("100");var old=legacy.create(request(e,"10"));issuer.issue(key(),request(d,"10"));
        assertThatThrownBy(()->db.update("update linha_documento_financeiro set id_pendente=? where id=?",d.pending(),old.linhas().getFirst().id()))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
        assertThat(db.queryForObject("select id_pendente from linha_documento_financeiro where id=?",Long.class,old.linhas().getFirst().id())).isEqualTo(e.pending());
    }

    @Test void directSqlCoreConsumptionCannotBypassDeferredOrImmediateChecks() {
        var d=debt("100");legacy.create(request(d,"10"));
        long ops=count("financial_operation"),allocs=count("financial_allocation"),components=count("financial_component");
        for(int mode=0;mode<3;mode++) {
            final int timing=mode;
            assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                if(timing==2) verifyConstraintTiming(2);
                long op=db.queryForObject("""
                    insert into financial_operation(empresa_id,cliente_id,moeda_id,kind,request_key,request_payload,actor,reason)
                    values(1,?,'EUR','SETTLE',?,'raw','B1_EMISSOR','raw') returning id
                    """,Long.class,client,key());
                db.update("insert into financial_allocation(operation_id,position_id,empresa_id,cliente_id,moeda_id,amount,effect) values(?,?,1,?,'EUR',10,'CONSUME')",op,d.position(),client);
                db.update("update financial_position set available=available-10 where id=?",d.position());
                db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_IN',10)",op);
                if(timing==1) db.execute("set constraints all immediate");
                return null;
            })).isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
            assertThat(count("financial_operation")).isEqualTo(ops);assertThat(count("financial_allocation")).isEqualTo(allocs);assertThat(count("financial_component")).isEqualTo(components);
            assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
        }
    }
    @Test void staleRepeatableReadCannotIssueCoreReceiptAfterLegacyCommit() throws Exception {
        var d=debt("100");var ready=new CountDownLatch(1);var legacyDone=new CountDownLatch(1);
        var pool=Executors.newSingleThreadExecutor();
        try {
            var future=pool.submit(()->{
                var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);
                transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
                return transaction.execute(status->{
                    db.queryForObject("select count(*) from pendente",Long.class);ready.countDown();
                    try {assertThat(legacyDone.await(15,TimeUnit.SECONDS)).isTrue();}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
                    return issuer.issue(key(),request(d,"10"));
                });
            });
            assertThat(ready.await(15,TimeUnit.SECONDS)).isTrue();
            legacy.create(request(d,"10"));legacyDone.countDown();
            assertThatThrownBy(()->future.get(20,TimeUnit.SECONDS)).hasStackTraceContaining("could not serialize access due to concurrent update");
            assertThat(numerator()).isEqualTo(1);assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
        } finally {legacyDone.countDown();pool.shutdownNow();}
    }
    @Test void lateOriginCannotHideExistingMixedConsumption() {
        var d=debt("100",false);legacy.create(request(d,"10"));
        var p=core.create(scope(),key(),FinancialCore.Nature.DEBT,"DOCUMENTO_COMERCIAL:"+d.document(),"FT",m("100"),"B1_EMISSOR");
        core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(p.id(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR");
        assertThatThrownBy(()->db.update("insert into financial_document_origin(document_id,position_id) values(?,?)",d.document(),p.id()))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
        assertThat(db.queryForObject("select count(*) from financial_document_origin where document_id=?",Long.class,d.document())).isZero();
    }

    @Test void directLegacyReactivationCannotBypassCircuitExclusion() {
        var d=debt("100");var old=legacy.create(request(d,"10"));legacy.anular(old.id());
        issuer.issue(key(),request(d,"10"));
        assertThatThrownBy(()->db.update("update documento_financeiro set anulado=false where id=?",old.id()))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Incompatible liquidation circuits");
        assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,old.id())).isTrue();
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("90");
    }

    @Test void documentaryOriginWithoutSharedIdentityIsRejected() {
        var d=debt("100",false);db.update("delete from pendente where id=?",d.pending());
        var p=core.create(scope(),key(),FinancialCore.Nature.DEBT,"DOCUMENTO_COMERCIAL:"+d.document(),"FT",m("100"),"B1_EMISSOR");
        assertThatThrownBy(()->db.update("insert into financial_document_origin(document_id,position_id) values(?,?)",d.document(),p.id()))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Shared documentary debt identity is required");
    }
    @Test void mappedConsumptionWithoutSharedIdentityIsRejected() {
        var d=debt("100");db.update("delete from pendente where id=?",d.pending());long operations=count("financial_operation");
        assertThatThrownBy(()->core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR"))
            .isInstanceOf(RuntimeException.class).hasStackTraceContaining("Shared documentary debt identity is required");
        assertThat(count("financial_operation")).isEqualTo(operations);assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
    }

    @Test void staleRecreatedIdentityMustObserveMappedPosition() throws Exception {
        var d=debt("100");var ready=new CountDownLatch(1);var changed=new CountDownLatch(1);
        var pool=Executors.newSingleThreadExecutor();
        try {
            var future=pool.submit(()->{
                var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);
                transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
                return transaction.execute(status->{
                    db.queryForObject("select count(*) from pendente",Long.class);ready.countDown();
                    try {assertThat(changed.await(15,TimeUnit.SECONDS)).isTrue();}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
                    return db.update("""
                        insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,
                          serie_documento,valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
                        select id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
                          valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda from pendente where id=?
                        """,d.pending());
                });
            });
            assertThat(ready.await(15,TimeUnit.SECONDS)).isTrue();
            core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR");
            db.update("delete from pendente where id=?",d.pending());changed.countDown();
            assertThatThrownBy(()->future.get(20,TimeUnit.SECONDS)).hasStackTraceContaining("could not serialize access due to concurrent update");
            assertThat(db.queryForObject("select count(*) from pendente where id_documento_comercial=?",Long.class,d.document())).isZero();
            assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("90");
        } finally {changed.countDown();pool.shutdownNow();}
    }

    void raceWrite(boolean allocation,Debt d,long position) {
        if(!allocation) {
            db.update("insert into financial_document_origin(document_id,position_id) values(?,?)",d.document(),position);
            return;
        }
        long op=db.queryForObject("""
            insert into financial_operation(empresa_id,cliente_id,moeda_id,kind,request_key,request_payload,actor,reason)
            values(1,?,'EUR','SETTLE',?,'race','B1_EMISSOR','race') returning id
            """,Long.class,client,key());
        db.update("insert into financial_allocation(operation_id,position_id,empresa_id,cliente_id,moeda_id,amount,effect) values(?,?,1,?,'EUR',10,'CONSUME')",op,position,client);
        db.update("update financial_position set available=available-10 where id=?",position);
        db.update("insert into financial_component(operation_id,kind,amount) values(?,'CASH_IN',10)",op);
    }
    void awaitPhase(CountDownLatch latch) {
        try {assertThat(latch.await(15,TimeUnit.SECONDS)).isTrue();}
        catch(InterruptedException e) {Thread.currentThread().interrupt();throw new IllegalStateException(e);}
    }
    List<Object> raceOriginAgainstAllocation(int isolation,boolean allocationFirst,boolean returnDeferred,Debt d,long position) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var firstReady=new CountDownLatch(1);
        var secondStarted=new CountDownLatch(1);var secondReady=new CountDownLatch(1);var commit=new CountDownLatch(1);
        String secondName="b2-origin-race-"+key();
        java.util.function.BiFunction<Boolean,Boolean,Object> writer=(first,allocation)->{
            try {
                var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);transaction.setIsolationLevel(isolation);
                return transaction.execute(status->{
                    if(!first) db.queryForObject("select set_config('application_name',?,true)",String.class,secondName);
                    db.queryForObject("select count(*) from financial_document_origin",Long.class); // Establish RR snapshot before the other commit.
                    if(!first) secondStarted.countDown();
                    raceWrite(allocation,d,position);
                    db.execute("set constraints all immediate");
                    if(returnDeferred) db.execute("set constraints all deferred");
                    (first?firstReady:secondReady).countDown();awaitPhase(commit);
                    return Boolean.TRUE;
                });
            } catch(RuntimeException ex) {return ex;}
            finally {if(first) firstReady.countDown();else secondStarted.countDown();}
        };
        try {
            var first=pool.submit(()->writer.apply(true,allocationFirst));awaitPhase(firstReady);
            var second=pool.submit(()->writer.apply(false,!allocationFirst));awaitPhase(secondStarted);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);boolean waiting=false;
            while(secondReady.getCount()!=0 && !second.isDone() && System.nanoTime()<deadline) {
                waiting=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from pg_stat_activity where application_name=? and wait_event_type='Lock')",Boolean.class,secondName));
                if(waiting) break;Thread.sleep(10);
            }
            assertThat(waiting || secondReady.getCount()==0 || second.isDone()).as("second writer must either finish checks or wait on database lock").isTrue();
            commit.countDown();return List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
        } finally {commit.countDown();pool.shutdownNow();}
    }
    boolean mixedDebt(long pending) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from pendente p join financial_document_origin o on o.document_id=p.id_documento_comercial
            join financial_allocation a on a.position_id=o.position_id where p.id=? and a.effect='CONSUME'
            and not exists(select 1 from financial_allocation r where r.reverse_of=a.id)
            and exists(select 1 from linha_documento_financeiro l join documento_financeiro f on f.id=l.id_documento_financeiro
            left join financial_receipt receipt on receipt.document_id=f.id where l.id_pendente=p.id and not f.anulado and receipt.document_id is null))
            """,Boolean.class,pending));
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> originAllocationRaces() {
        var cases=new ArrayList<org.junit.jupiter.params.provider.Arguments>();
        for(int isolation:List.of(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED,org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ))
            for(boolean first:List.of(true,false)) for(boolean deferred:List.of(true,false))
                cases.add(org.junit.jupiter.params.provider.Arguments.of(isolation,first,deferred));
        return cases.stream();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("originAllocationRaces")
    void concurrentOriginAndSqlAllocationCannotCommitMixedDebt(int isolation,boolean allocationFirst,boolean deferred) throws Exception {
        var d=debt("100",false);legacy.create(request(d,"30"));
        var p=core.create(scope(),key(),FinancialCore.Nature.DEBT,"DOCUMENTO_COMERCIAL:"+d.document(),"FT",m("100"),"B1_EMISSOR");
        var result=raceOriginAgainstAllocation(isolation,allocationFirst,deferred,d,p.id());
        assertThat(result.getFirst()).isEqualTo(Boolean.TRUE);
        assertThat(result.get(1)).isInstanceOf(RuntimeException.class);
        var exception=(RuntimeException)result.get(1);
        assertThat(exception).hasStackTraceContaining(isolation==org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ
                ? "could not serialize access due to concurrent update" : "Incompatible liquidation circuits");
        assertThat(mixedDebt(d.pending())).isFalse();
        assertThat(queries.position(scope(),p.id()).residual()).isEqualByComparingTo(allocationFirst?"90":"100");
        assertThat(db.queryForObject("select count(*) from financial_document_origin where position_id=?",Long.class,p.id())).isEqualTo(allocationFirst?0L:1L);
        assertThat(numerator()).isEqualTo(1);
    }
    Object verifyPendingBeforeResource(Debt d,Callable<?> action,String table,long resource) throws Exception {
        var pool=Executors.newSingleThreadExecutor();var started=new CountDownLatch(1);
        var future=new java.util.concurrent.atomic.AtomicReference<Future<?>>();String name="b2-lock-order-"+key();
        try {
            new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                db.queryForList("select id from pendente where id=? for update",d.pending());
                future.set(pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(worker->{
                    db.queryForObject("select set_config('application_name',?,true)",String.class,name);started.countDown();
                    try {return action.call();}catch(RuntimeException e){throw e;}catch(Exception e){throw new IllegalStateException(e);}
                })));
                awaitPhase(started);boolean waiting=false;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(!waiting && System.nanoTime()<deadline) {
                    waiting=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from pg_stat_activity where application_name=? and wait_event_type='Lock')",Boolean.class,name));
                    if(!waiting) try {Thread.sleep(10);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                }
                assertThat(waiting).isTrue();
                // If the worker acquired this resource before Pendente, NOWAIT detects the inversion.
                db.queryForList("select id from "+table+" where id=? for update nowait",resource);
                return null;
            });
            return future.get().get(15,TimeUnit.SECONDS);
        } finally {pool.shutdownNow();}
    }
    @Test void genericReverseLocksPendingBeforePositionAndPreservesHistory() throws Exception {
        var d=debt("100");long op=core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR");
        long reversal=(Long)verifyPendingBeforeResource(d,()->core.reverse(scope(),key(),op,"Generic reversal","B1_EMISSOR"),"financial_position",d.position());
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
        assertThat(db.queryForObject("select reverse_of from financial_operation where id=?",Long.class,reversal)).isEqualTo(op);
    }
    @Test void invoiceCancellationLocksPendingBeforeDocumentAndPosition() throws Exception {
        var d=debt("100");db.update("update documento_comercial set id_emissor='B1_EMISSOR' where id=?",d.document());
        verifyPendingBeforeResource(d,()->commercial.anular(d.document(),new AnularDocumentoRequest("Lock order regression")),"documento_comercial",d.document());
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,d.document())).isEqualTo("ANULADO");
        assertThat(queries.position(scope(),d.position()).residual()).isZero();
        assertThat(db.queryForObject("select cancelled from financial_position where id=?",Boolean.class,d.position())).isTrue();
    }

    @Test void legacyReceiptCancellationLocksPendingBeforeReceipt() throws Exception {
        var d=debt("100");
        var receipt=legacy.create(request(d,"30"));
        verifyPendingBeforeResource(d,()->legacy.anular(receipt.id()),"documento_financeiro",receipt.id());
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending()))
                .isEqualByComparingTo("100");
    }

    @Test void legacyCancellationDoesNotEraseConcurrentReceipt() throws Exception {
        var d=debt("100");
        var first=legacy.create(request(d,"30"));
        var pool=Executors.newSingleThreadExecutor();
        var started=new CountDownLatch(1);
        String workerName="nc-cancel-"+key();
        try {
            @SuppressWarnings("unchecked")
            Future<?>[] cancellation = new Future<?>[1];
            new org.springframework.transaction.support.TransactionTemplate(tx).execute(status -> {
                db.queryForList("select id from pendente where id=? for update",d.pending());
                cancellation[0]=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(worker -> {
                    db.queryForObject("select set_config('application_name',?,true)",String.class,workerName);
                    started.countDown();
                    return legacy.anular(first.id());
                }));
                awaitPhase(started);
                boolean waiting=false;
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while (!waiting && System.nanoTime()<deadline) {
                    waiting=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from pg_stat_activity where application_name=? and wait_event_type='Lock')",Boolean.class,workerName));
                    if (!waiting) try { Thread.sleep(10); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
                }
                assertThat(waiting).isTrue();
                legacy.create(request(d,"20"));
                return null;
            });
            assertThatThrownBy(()->cancellation[0].get(15,TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasRootCauseMessage("Documento financeiro nao pode ser anulado porque o pendente teve movimentos posteriores");
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending()))
                    .isEqualByComparingTo("50");
            assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,first.id())).isFalse();
        } finally { pool.shutdownNow(); }
    }

    @Test void concurrentLegacyReceiptCancellationsRestoreDebtOnlyOnce() throws Exception {
        var d=debt("100");
        var receipt=legacy.create(request(d,"30"));
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            Callable<Boolean> attempt=()->{
                start.await();
                try { legacy.anular(receipt.id()); return true; }
                catch (RuntimeException rejected) {
                    assertThat(rejected).hasMessageContaining("ja se encontra anulado");
                    return false;
                }
            };
            var first=pool.submit(attempt);
            var second=pool.submit(attempt);
            start.countDown();
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending()))
                    .isEqualByComparingTo("100");
        } finally { pool.shutdownNow(); }
    }

    @Test void cancellationLocksSeveralPendingsInIdOrderEvenWhenLinesAreReversed() throws Exception {
        var first=debt("100");
        var second=debt("100");
        var receipt=legacy.create(request(LocalDate.of(2026,2,1),List.of(line(second,"30"),line(first,"20"))));
        verifyPendingBeforeResource(first,()->legacy.anular(receipt.id()),"pendente",second.pending());
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,first.pending()))
                .isEqualByComparingTo("100");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,second.pending()))
                .isEqualByComparingTo("100");
    }

    /** Fixture sintética com referência, linhas e prova documental simulada; não é emissão assinada. */
    private Debt ncDebt(String amount) {
        String sourceSerie="S"+serie;
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01') on conflict do nothing",sourceSerie);
        long n=++invoiceSequence;
        long doc=db.queryForObject("""
            insert into documento_comercial(id_tipo_documento,serie,numero_documento,estado,data_emissao,id_cliente,
              id_armazem_carga,id_moeda,id_riva,id_ppagamento,id_transporte,cliente_nome,cliente_nif,cliente_morada,
              cliente_cod_postal,cliente_pais,data_carga,carga_nome,carga_morada,carga_cod_postal,carga_localidade,carga_pais,
              data_vencimento,valor_total,numero_documento_completo)
            values('FT',?,?,'EMITIDO','2026-01-01',?,'B1A','EUR','CON','P30','B1T','Teste','999999990','Rua',
              '1000-020','PT','2026-01-01','Teste','Rua','1000-020','Lisboa','PT','2026-01-31',?,?) returning id
            """,Long.class,sourceSerie,n,client,m(amount),"FT "+sourceSerie+"/"+n);
        long pending=db.queryForObject("""
            insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
              valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
            values(?,?,'FT',?,?,?,?,'2026-01-01','2026-01-31','EUR') returning id
            """,Long.class,doc,client,n,sourceSerie,m(amount),m(amount));
        return new Debt(doc,pending,0);
    }

    private long laboratoryCredit(Debt source, String value) {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('NC','NC26','Teste',0,'NCT','2026-01-01') on conflict do nothing");
        long note=db.queryForObject("""
                insert into documento_comercial(id_tipo_documento,serie,numero_documento,estado,data_emissao,id_cliente,
                id_armazem_carga,id_moeda,id_riva,id_ppagamento,id_transporte,cliente_nome,cliente_nif,cliente_morada,
                cliente_cod_postal,cliente_pais,data_carga,carga_nome,carga_morada,carga_cod_postal,carga_localidade,carga_pais,
                data_vencimento,valor_total,numero_documento_completo)
                values('NC','NC26',?,'RASCUNHO','2026-01-01',?,'B1A','EUR','CON','P30','B1T','Teste','999999990','Rua',
                '1000-020','PT','2026-01-01','Teste','Rua','1000-020','Lisboa','PT','2026-01-31',?,?) returning id
                """,Long.class,client,client,m(value),"NC NC26/"+client);
        String invoice=db.queryForObject("select numero_documento_completo from documento_comercial where id=?",String.class,source.document());
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção sintética')",note,source.document(),invoice);
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=ncFixtureLine(source.document(),article,tax,m("100")), line=ncFixtureLine(note,article,tax,m(value));
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,line,original);
        new org.springframework.transaction.support.TransactionTemplate(tx).executeWithoutResult(status -> {
            db.update("insert into demo_saft_signature_evidence(documento_id,numero_documento,key_version,public_key,signed_bytes,signature,line_facts,envelope,envelope_signature) values (?,?,'1',decode('00','hex'),decode('00','hex'),decode('00','hex'),'[]'::jsonb,decode('00','hex'),decode('00','hex'))",note,"NC NC26/"+client);
            db.update("update documento_comercial set estado='EMITIDO',qr_payload_version='TUULI-DEMO-1',qr_payload=? where id=?","TUULI-DEMO-1\n{\"signature\":\"AA==\"}",note);
            new NotaCreditoLedger(db).registarCredito(note,source.document());
        });
        return note;
    }

    private long ncFixtureLine(long document,String article,String tax,BigDecimal value) {
        return db.queryForObject("""
            insert into linha_documento_comercial(id_documento_comercial,numero_linha,id_artigo,descricao,quantidade,preco_unitario,
              valor_bruto,tipo_desconto,desconto,valor_desconto,valor_linha,id_tipo_taxa_iva,percentagem_iva,artigo_codigo,
              tipo_taxa_iva_codigo,base_tributavel,valor_imposto,total_linha,fiscal_tratamento_liquidacao,fiscal_misencao_codigo,fiscal_fundamento)
            values (?,1,?,'Teste',1,?,?,'VALOR',0,0,?,?,0,?,'ISENTA',?,0,?,'NORMAL','M07','Isenção sintética') returning id
            """,Long.class,document,article,value,value,value,tax,article,value,value);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalNoteWithCreditCannotBeCancelledWithoutReversal() {
        var source=ncDebt("100");
        long note=laboratoryCredit(source,"60");
        assertThatThrownBy(()->db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",note))
                .hasStackTraceContaining("NC com crédito registado exige estorno próprio");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("EMITIDO");
        assertThat(db.queryForObject("select valor from nc_credito where documento_nc_id=?",BigDecimal.class,note)).isEqualByComparingTo("60");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalOriginalApplicationCannotBeReusedAsCustomerCredit() {
        var source=ncDebt("100"); var destination=debt("100");
        long note=laboratoryCredit(source,"60");
        long receiptsBefore=count("documento_financeiro");
        new org.springframework.transaction.support.TransactionTemplate(tx).executeWithoutResult(status->{
            db.update("insert into nc_aplicacao_origem values (?,?,40,100,60)",note,source.pending());
        });
        var ledger=new NotaCreditoLedger(db);
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->
                ledger.compensar(UUID.randomUUID(),note,destination.pending(),m("21"),"B1_EMISSOR")))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("insert into nc_compensacao(id,documento_nc_id,pendente_id,valor,utilizador_codigo) values (?,?,?,21,'B1_EMISSOR')",
                UUID.randomUUID(),note,destination.pending())).hasStackTraceContaining("Compensação excede crédito ou pendente");
        new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->
                ledger.compensar(UUID.randomUUID(),note,destination.pending(),m("20"),"B1_EMISSOR"));
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,source.pending())).isEqualByComparingTo("60");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,destination.pending())).isEqualByComparingTo("80");
        assertThat(count("documento_financeiro")).isEqualTo(receiptsBefore);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalOriginalApplicationRequiresAtomicBalanceAndCannotFollowCompensation() {
        var source=ncDebt("100"); var destination=debt("100"); long note=laboratoryCredit(source,"60");
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            db.update("insert into nc_aplicacao_origem values (?,?,40,100,60)",note,source.pending());
            throw new IllegalStateException("falha simulada após aplicação");
        })).hasStackTraceContaining("falha simulada após aplicação");
        assertThat(db.queryForObject("select count(*) from nc_aplicacao_origem where documento_nc_id=?",Long.class,note)).isZero();
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,source.pending())).isEqualByComparingTo("100");
        var ledger=new NotaCreditoLedger(db);
        new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->
                ledger.compensar(UUID.randomUUID(),note,destination.pending(),m("60"),"B1_EMISSOR"));
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            db.update("insert into nc_aplicacao_origem values (?,?,40,100,60)",note,source.pending());
            return null;
        })).hasStackTraceContaining("Aplicação à factura de origem não corresponde ao crédito e ao saldo");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,source.pending())).isEqualByComparingTo("100");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,destination.pending())).isEqualByComparingTo("40");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalOriginApplicationAndCompensationCannotOverconsumeConcurrently() throws Exception {
        var source=ncDebt("100"); var destination=debt("100"); long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db);
        var outcomes=concurrent(
                ()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                    db.update("insert into nc_aplicacao_origem values (?,?,40,100,60)",note,source.pending());
                    return "ORIGEM";
                }),
                ()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                    ledger.compensar(UUID.randomUUID(),note,destination.pending(),m("60"),"B1_EMISSOR");
                    return "DESTINO";
                })
        );
        assertThat(outcomes.stream().filter(String.class::isInstance).count()).isEqualTo(1);
        BigDecimal original=db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,source.pending());
        BigDecimal target=db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,destination.pending());
        assertThat((original.compareTo(m("60"))==0 && target.compareTo(m("100"))==0)
                || (original.compareTo(m("100"))==0 && target.compareTo(m("40"))==0)).isTrue();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalInvoiceWithCreditApplicationCannotBeCancelledWithoutReversal() {
        var source=ncDebt("100"); long note=laboratoryCredit(source,"60");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01') on conflict do nothing",serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO");
        long pending=db.queryForObject("""
                insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
                valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
                values (?,?,'FT',1,?,100,100,'2026-01-01','2026-01-31','EUR') returning id
                """,Long.class,invoice,client,serie);
        new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->
                new NotaCreditoLedger(db).compensar(UUID.randomUUID(),note,pending,m("30"),"B1_EMISSOR"));
        assertThatThrownBy(()->db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice))
                .hasStackTraceContaining("Factura com compensação de crédito não pode ser anulada sem estorno");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,invoice)).isEqualTo("EMITIDO");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("70");
        assertThat(db.queryForObject("select count(*) from nc_compensacao where pendente_id=?",Long.class,pending)).isEqualTo(1);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalCompensationFirstBlocksInvoiceCancellation() throws Exception { checkCompensationCancellationOrder(true); }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalInvoiceCancellationFirstBlocksCompensation() throws Exception { checkCompensationCancellationOrder(false); }

    private void checkCompensationCancellationOrder(boolean compensateFirst) throws Exception {
        var source=ncDebt("100"); long note=laboratoryCredit(source,"60");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01') on conflict do nothing",serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO");
        long pending=db.queryForObject("""
                insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
                valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
                values (?,?,'FT',1,?,100,100,'2026-01-01','2026-01-31','EUR') returning id
                """,Long.class,invoice,client,serie);
        var firstUpdated=new CountDownLatch(1); var secondStarted=new CountDownLatch(1);
        var secondPid=new java.util.concurrent.atomic.AtomicInteger(); var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                if (compensateFirst) new NotaCreditoLedger(db).compensar(UUID.randomUUID(),note,pending,m("30"),"B1_EMISSOR");
                else db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice);
                firstUpdated.countDown();
                try { if (!secondStarted.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Segundo pedido não iniciou"); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
                boolean waiting=false;
                for (int attempt=0;attempt<500 && !waiting;attempt++) {
                    waiting=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from pg_stat_activity where pid=? and wait_event_type='Lock')",Boolean.class,secondPid.get()));
                    if (!waiting) try { Thread.sleep(10); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
                }
                if (!waiting) throw new IllegalStateException("A segunda transacção não aguardou pelo bloqueio");
                return "OK";
            }));
            var second=pool.submit(()->{
                if (!firstUpdated.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Primeiro pedido não obteve o bloqueio");
                try {
                    return new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                        secondPid.set(db.queryForObject("select pg_backend_pid()",Integer.class)); secondStarted.countDown();
                        if (compensateFirst) db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice);
                        else new NotaCreditoLedger(db).compensar(UUID.randomUUID(),note,pending,m("30"),"B1_EMISSOR");
                        return "OK";
                    });
                } catch (RuntimeException expected) { return expected; }
            });
            assertThat(first.get(20,TimeUnit.SECONDS)).isEqualTo("OK"); var failure=second.get(20,TimeUnit.SECONDS);
            assertThat(failure).isInstanceOf(RuntimeException.class);
            assertThat((RuntimeException)failure).hasStackTraceContaining(compensateFirst
                    ? "Factura com compensação de crédito não pode ser anulada sem estorno"
                    : "O documento do pendente não está activo");
            assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,invoice)).isEqualTo(compensateFirst?"EMITIDO":"ANULADO");
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo(compensateFirst?"70":"100");
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalReferenceRejectsWrongOriginAndCannotChangeAfterEmission() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01')",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO");
        long note=laboratoryCommercialDocument("NC","RASCUNHO");
        assertThatThrownBy(()->db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT ERRADA/1"))
                .hasStackTraceContaining("não corresponde a factura activa");
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/1");
        db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
        assertThatThrownBy(()->db.update("update nc_referencia set motivo='Outro' where documento_nc_id=?",note))
                .hasStackTraceContaining("apenas pode ser alterada enquanto a NC é rascunho");
    }

    long laboratoryCommercialDocument(String type, String state) {
        return laboratoryCommercialDocument(type,state,1);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalLineBindingRejectsAnotherInvoiceAndCannotBeChangedAfterEmission() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01')",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO",1);
        long other=laboratoryCommercialDocument("FT","EMITIDO",2);
        long note=laboratoryCommercialDocument("NC","RASCUNHO",1);
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/1");
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=laboratoryLine(invoice,article,tax);
        long unrelated=laboratoryLine(other,article,tax);
        long rectification=laboratoryLine(note,article,tax);
        assertThatThrownBy(()->db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,unrelated))
                .hasStackTraceContaining("linha da factura de origem inválida");
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,original);
        assertThatThrownBy(()->db.update("update nc_referencia set documento_origem_id=?,numero_origem=? where documento_nc_id=?",other,"FT "+serie+"/2",note))
                .hasStackTraceContaining("Remova os vínculos de linhas antes de trocar a factura");
        db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
        assertThatThrownBy(()->db.update("delete from nc_linha_origem_rascunho where linha_nc_id=?",rectification))
                .hasStackTraceContaining("apenas pode ser alterado enquanto a NC é rascunho");
        assertThatThrownBy(()->db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice))
                .hasStackTraceContaining("Factura com nota de crédito activa não pode ser anulada");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,invoice)).isEqualTo("EMITIDO");
        assertThat(db.queryForObject("select count(*) from nc_linha_origem_rascunho where linha_nc_id=?",Long.class,rectification)).isEqualTo(1);
    }

    long laboratoryLine(long document,String article,String tax) {
        return db.queryForObject("""
                insert into linha_documento_comercial(id_documento_comercial,numero_linha,id_artigo,descricao,quantidade,
                preco_unitario,valor_bruto,tipo_desconto,desconto,valor_desconto,valor_linha,id_tipo_taxa_iva,percentagem_iva)
                values (?,1,?,'Teste',1,100,100,'VALOR',0,0,100,?,23) returning id
                """,Long.class,document,article,tax);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalLineLedgerRejectsAmountsDifferentFromTheNoteSnapshot() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01')",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO");
        long note=laboratoryCommercialDocument("NC","RASCUNHO");
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/1");
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=laboratoryLine(invoice,article,tax), rectification=laboratoryLine(note,article,tax);
        db.update("update linha_documento_comercial set artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=100,valor_imposto=23,total_linha=123,fiscal_tratamento_liquidacao='NORMAL' where id=?",article,tax,original);
        db.update("update linha_documento_comercial set quantidade=.3,valor_bruto=30,valor_linha=30,artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=30,valor_imposto=6.9,total_linha=36.9 where id=?",article,tax,rectification);
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,original);
        db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
        db.update("insert into nc_credito values (?,?,?,'EUR',36.9)",note,invoice,client);
        assertThatThrownBy(()->db.update("insert into nc_rectificacao_linha values (?,?,?,.3,31,6.9)",note,rectification,original))
                .hasStackTraceContaining("Dados ou montantes históricos da linha não reconciliam");
        assertThat(db.queryForObject("select count(*) from nc_rectificacao_linha where documento_nc_id=?",Long.class,note)).isZero();
        // A monetary-only correction does not consume product quantity.
        db.update("insert into nc_rectificacao_linha values (?,?,?,0,30,6.9)",note,rectification,original);
        assertThat(db.queryForObject("select count(*) from nc_rectificacao_linha where documento_nc_id=?",Long.class,note)).isEqualTo(1);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalHistoricalResidueRollsBackNoteAndCreditWithoutChangingDebt() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01')",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO"), note=laboratoryCommercialDocument("NC","RASCUNHO");
        long pending=db.queryForObject("""
                insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
                valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
                values (?,?,'FT',1,?,123.005,123.005,'2026-01-01','2026-01-31','EUR') returning id
                """,Long.class,invoice,client,serie);
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/1");
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=laboratoryLine(invoice,article,tax), rectification=laboratoryLine(note,article,tax);
        db.update("update linha_documento_comercial set artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=100.005,valor_imposto=23,total_linha=123.005 where id=?",article,tax,original);
        db.update("update linha_documento_comercial set quantidade=.3,valor_bruto=30,valor_linha=30,artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=30,valor_imposto=6.9,total_linha=36.9 where id=?",article,tax,rectification);
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,original);
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
            db.update("insert into nc_credito values (?,?,?,'EUR',36.9)",note,invoice,client);
            db.update("insert into nc_rectificacao_linha values (?,?,?,0,30,6.9)",note,rectification,original);
            return null;
        })).hasStackTraceContaining("Dados ou montantes históricos da linha não reconciliam");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("RASCUNHO");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123.005");
        assertThat(db.queryForObject("select count(*) from nc_credito where documento_nc_id=?",Long.class,note)).isZero();
        assertThat(db.queryForObject("select count(*) from nc_rectificacao_linha where documento_nc_id=?",Long.class,note)).isZero();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalNcEvidenceRequiresBindingsAndCannotCommitWithoutIssuance() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        serie="NC26";
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01') on conflict do nothing",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO",client), note=laboratoryCommercialDocument("NC","RASCUNHO",client);
        String noteNumber="NC "+serie+"/"+client;
        String insert="insert into demo_saft_signature_evidence(documento_id,numero_documento,key_version,public_key,signed_bytes,signature,line_facts,envelope,envelope_signature) values (?,?,'1',decode('00','hex'),decode('00','hex'),decode('00','hex'),'[]'::jsonb,decode('00','hex'),decode('00','hex'))";
        assertThatThrownBy(()->db.update(insert,note,noteNumber)).hasStackTraceContaining("complete origin references");
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/"+client);
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=laboratoryLine(invoice,article,tax), rectification=laboratoryLine(note,article,tax);
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,original);
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            db.update(insert,note,noteNumber); db.execute("set constraints demo_saft_evidence_commit_guard immediate"); return null;
        })).hasStackTraceContaining("Demonstration evidence requires the matching issued document and signature");
        assertThat(db.queryForObject("select count(*) from demo_saft_signature_evidence where documento_id=?",Long.class,note)).isZero();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_COMMIT_LAB",matches="true")
    void experimentalNcCommitRequiresEvidenceAndExplicitCompensation() throws Exception {
        String serieRecibo=serie;
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        serie="NC26";
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01') on conflict do nothing",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","RASCUNHO",client), note=laboratoryCommercialDocument("NC","RASCUNHO",client);
        db.update("update documento_comercial set valor_total=123,estado='EMITIDO' where id=?",invoice);
        db.update("update documento_comercial set valor_total=36.9 where id=?",note);
        long pending=db.queryForObject("""
                insert into pendente(id_documento_comercial,id_cliente,id_tipo_documento,numero_documento,serie_documento,
                valor_documento,valor_pendente,data_documento,data_vencimento,id_moeda)
                values (?,?,'FT',?,?,123,123,'2026-01-01','2026-01-31','EUR') returning id
                """,Long.class,invoice,client,client,serie);
        String noteNumber="NC "+serie+"/"+client;
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/"+client);
        long family=db.queryForObject("insert into familia(descricao) values ('Teste NC') returning id",Long.class);
        String article="A"+key().replace("-","").substring(0,12).toUpperCase();
        String tax=db.queryForObject("select id from tipotaxaiva order by id limit 1",String.class);
        db.update("insert into artigo(codigo,descricao,unidade,id_familia,id_iva_compra,id_iva_venda,pvp,tipo_artigo) values (?,'Teste','UN',?,?,?,100,'ARTIGO')",article,family,tax,tax);
        long original=laboratoryLine(invoice,article,tax), rectification=laboratoryLine(note,article,tax);
        db.update("update linha_documento_comercial set artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=100,valor_imposto=23,total_linha=123,fiscal_tratamento_liquidacao='NORMAL' where id=?",article,tax,original);
        db.update("update linha_documento_comercial set quantidade=.3,valor_bruto=30,valor_linha=30,artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=30,valor_imposto=6.9,total_linha=36.9 where id=?",article,tax,rectification);
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,rectification,original);
        String evidence="insert into demo_saft_signature_evidence(documento_id,numero_documento,key_version,public_key,signed_bytes,signature,line_facts,envelope,envelope_signature) values (?,?,'1',decode('00','hex'),decode('00','hex'),decode('00','hex'),'[]'::jsonb,decode('00','hex'),decode('00','hex'))";
        var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);
        assertThatThrownBy(()->transaction.execute(status->{
            db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
            db.execute("set constraints nc_emissao_credito_commit immediate"); return null;
        })).hasStackTraceContaining("NC emitida sem registo financeiro correspondente");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("RASCUNHO");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123");
        assertThatThrownBy(()->transaction.execute(status->{
            db.update(evidence,note,noteNumber);
            db.update("update documento_comercial set estado='EMITIDO',qr_payload_version='TUULI-DEMO-1',qr_payload=? where id=?","TUULI-DEMO-1\n{\"signature\":\"AA==\"}",note);
            db.update("insert into nc_credito values (?,?,?,'EUR',36.9)",note,invoice,client);
            db.execute("set constraints nc_credito_integridade_commit immediate"); return null;
        })).hasStackTraceContaining("NC sem prova de todas as linhas rectificadas");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("RASCUNHO");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select count(*) from demo_saft_signature_evidence where documento_id=?",Long.class,note)).isZero();
        assertThatThrownBy(()->transaction.execute(status->{
            db.update("update linha_documento_comercial set percentagem_iva=22 where id=?",rectification);
            db.update(evidence,note,noteNumber);
            db.update("update documento_comercial set estado='EMITIDO',qr_payload_version='TUULI-DEMO-1',qr_payload=? where id=?","TUULI-DEMO-1\n{\"signature\":\"AA==\"}",note);
            new NotaCreditoLedger(db).registarCredito(note,invoice);
            return null;
        })).hasStackTraceContaining("Dados ou montantes históricos da linha não reconciliam");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("RASCUNHO");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select count(*) from nc_credito where documento_nc_id=?",Long.class,note)).isZero();
        assertThat(db.queryForObject("select count(*) from demo_saft_signature_evidence where documento_id=?",Long.class,note)).isZero();
        transaction.executeWithoutResult(status->{
            db.update(evidence,note,noteNumber);
            db.update("update documento_comercial set estado='EMITIDO',qr_payload_version='TUULI-DEMO-1',qr_payload=? where id=?","TUULI-DEMO-1\n{\"signature\":\"AA==\"}",note);
            new NotaCreditoLedger(db).registarCredito(note,invoice);
        });
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select count(*) from nc_aplicacao_origem where documento_nc_id=?",Long.class,note)).isZero();
        assertThat(db.queryForObject("select valor from nc_credito where documento_nc_id=?",BigDecimal.class,note)).isEqualByComparingTo("36.90");
        var antes=pendenteService.diagnosticoContaCorrenteCliente(client).totais().getFirst();
        assertThat(antes.valorPendente()).isEqualByComparingTo("123");
        assertThat(antes.creditoDisponivel()).isEqualByComparingTo("36.90");
        assertThat(antes.saldoLiquido()).isEqualByComparingTo("86.10");
        assertThat(antes.valorRecebidoAtivo()).isEqualByComparingTo("0");
        var listagemAntes=listagensService.pendentes(List.of(client));
        assertThat(listagemAntes.totais().recebido()).isEqualByComparingTo("0");
        assertThat(listagemAntes.totais().pendente()).isEqualByComparingTo("123");
        assertThat(extratoClienteService.getExtrato(client,LocalDate.of(2026,1,1),LocalDate.of(2026,12,31)).moedas().getFirst().totalFinal().saldo()).isEqualByComparingTo("86.10");
        verificarExportacoesNc("123.00","0.00","86.10");
        UUID falha=UUID.randomUUID();
        assertThatThrownBy(() -> transaction.execute(status -> {
            new NotaCreditoLedger(db).compensar(falha,note,pending,m("36.90"),"B1_EMISSOR");
            throw new IllegalStateException("falha induzida após compensação");
        })).hasMessageContaining("falha induzida");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("123");
        assertThat(db.queryForObject("select count(*) from nc_compensacao where id=?",Long.class,falha)).isZero();
        UUID tentativa1=UUID.randomUUID(), tentativa2=UUID.randomUUID();
        var pool=Executors.newFixedThreadPool(2);
        var inicio=new CountDownLatch(1);
        try {
            java.util.function.Function<UUID,Callable<Boolean>> pedido=id -> ()-> {
                inicio.await();
                try {
                    transaction.execute(status -> new NotaCreditoLedger(db).compensar(id,note,pending,m("36.90"),"B1_EMISSOR"));
                    return true;
                } catch (com.ar2lda.fac.exception.BadRequestException recusada) { return false; }
            };
            var primeira=pool.submit(pedido.apply(tentativa1)); var segunda=pool.submit(pedido.apply(tentativa2)); inicio.countDown();
            assertThat(List.of(primeira.get(15,TimeUnit.SECONDS),segunda.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        } finally { pool.shutdownNow(); }
        UUID compensacao=db.queryForObject("select id from nc_compensacao where documento_nc_id=?",UUID.class,note);
        transaction.executeWithoutResult(status -> new NotaCreditoLedger(db).compensar(compensacao,note,pending,m("36.90"),"B1_EMISSOR"));
        assertThat(db.queryForObject("select count(*) from nc_compensacao where documento_nc_id=?",Long.class,note)).isEqualTo(1);
        var depois=pendenteService.diagnosticoContaCorrenteCliente(client).totais().getFirst();
        assertThat(depois.valorPendente()).isEqualByComparingTo("86.10");
        assertThat(depois.creditoDisponivel()).isEqualByComparingTo("0");
        assertThat(depois.saldoLiquido()).isEqualByComparingTo("86.10");
        assertThat(depois.valorRecebidoAtivo()).isEqualByComparingTo("0");
        var listagemDepois=listagensService.pendentes(List.of(client));
        assertThat(listagemDepois.totais().recebido()).isEqualByComparingTo("0");
        assertThat(listagemDepois.totais().pendente()).isEqualByComparingTo("86.10");
        verificarExportacoesNc("86.10","0.00","86.10");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("86.10");
        assertThat(db.queryForObject("select count(*) from nc_rectificacao_linha where documento_nc_id=?",Long.class,note)).isEqualTo(1);
        db.update("update documento_comercial set impresso=true where id=?",note);
        assertThat(db.queryForObject("select impresso from documento_comercial where id=?",Boolean.class,note)).isTrue();
        assertThatThrownBy(()->transaction.execute(status->{
            db.execute("set constraints all immediate");
            db.update("update documento_comercial set valor_total=1 where id=?",note);
            return null;
        })).hasStackTraceContaining("NC emitida não pode ser alterada sem procedimento de estorno");
        assertThat(db.queryForObject("select valor_total from documento_comercial where id=?",BigDecimal.class,note)).isEqualByComparingTo("36.90");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("86.10");
        var pagamento=new DocumentoFinanceiroCreateDto("BRC",serieRecibo,LocalDate.of(2026,2,1),client,"EUR","B1P",null,"B1_EMISSOR",null,List.of(new LinhaDocumentoFinanceiroCreateDto(pending,m("50"),m("0"),m("0"))));
        var recibo=legacy.create(pagamento);
        assertThat(recibo.valorPagamentoLiquido()).isEqualByComparingTo("50");
        var conta=pendenteService.diagnosticoContaCorrenteCliente(client).totais().getFirst();
        assertThat(conta.valorPendente()).isEqualByComparingTo("36.10");
        assertThat(conta.valorRecebidoAtivo()).isEqualByComparingTo("50");
        assertThat(conta.creditoDisponivel()).isEqualByComparingTo("0");
        assertThat(conta.saldoLiquido()).isEqualByComparingTo("36.10");
        var listagem=listagensService.pendentes(List.of(client));
        assertThat(listagem.totais().recebido()).isEqualByComparingTo("50");
        assertThat(listagem.totais().pendente()).isEqualByComparingTo("36.10");
        var extrato=extratoClienteService.getExtrato(client,LocalDate.of(2026,1,1),LocalDate.of(2026,12,31)).moedas().getFirst();
        assertThat(extrato.totalFinal().saldo()).isEqualByComparingTo("36.10");
        assertThat(extrato.movimentos()).hasSize(3);
        verificarExportacoesNc("36.10","50.00","36.10");
    }

    void verificarExportacoesNc(String pendente,String recebido,String saldo) throws Exception {
        var pdf=pendentesPdf.exportPendentes(List.of(client)).content();
        try (var doc=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            var texto=new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            assertThat(texto).contains(pendente.replace('.',','),recebido.replace('.',','));
        }
        try (var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(pendentesExcel.exportPendentes(List.of(client)).content()))) {
            boolean linha=false;
            for(var row:book.getSheetAt(0)) {
                var cell=row.getCell(1);
                if(cell!=null && cell.getCellType()==org.apache.poi.ss.usermodel.CellType.STRING && cell.getStringCellValue().startsWith("FT NC26/")) {
                    assertThat(row.getCell(5).getNumericCellValue()).isCloseTo(Double.parseDouble(recebido),within(0.001));
                    assertThat(row.getCell(6).getNumericCellValue()).isCloseTo(Double.parseDouble(pendente),within(0.001));
                    linha=true;
                }
            }
            assertThat(linha).isTrue();
        }
        var inicio=LocalDate.of(2026,1,1);var fim=LocalDate.of(2026,12,31);
        try (var doc=org.apache.pdfbox.Loader.loadPDF(extratoPdf.export(client,inicio,fim).content())) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains(saldo.replace('.',','));
        }
        try (var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(extratoExcel.export(client,inicio,fim).content()))) {
            boolean encontrado=false;
            for(var sheet:book) for(var row:sheet) for(var cell:row)
                if(cell.getCellType()==org.apache.poi.ss.usermodel.CellType.NUMERIC && Math.abs(cell.getNumericCellValue()-Double.parseDouble(saldo))<0.001) encontrado=true;
            assertThat(encontrado).isTrue();
        }
    }

    long laboratoryCommercialDocument(String type, String state, long number) {
        return db.queryForObject("""
                insert into documento_comercial(id_tipo_documento,serie,numero_documento,estado,data_emissao,id_cliente,
                id_armazem_carga,id_moeda,id_riva,id_ppagamento,id_transporte,cliente_nome,cliente_nif,cliente_morada,
                cliente_cod_postal,cliente_pais,data_carga,carga_nome,carga_morada,carga_cod_postal,carga_localidade,carga_pais,
                data_vencimento,valor_total,numero_documento_completo)
                values(?,?,?,?,'2026-01-01',?,'B1A','EUR','CON','P30','B1T','Teste','999999990','Rua',
                '1000-020','PT','2026-01-01','Teste','Rua','1000-020','Lisboa','PT','2026-01-31',100,?) returning id
                """,Long.class,type,serie,number,state,client,type+" "+serie+"/"+number);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalEmissionRechecksInvoiceAfterDraftWasCreated() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        serie="NC26";
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01') on conflict do nothing",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO",client);
        long note=laboratoryCommercialDocument("NC","RASCUNHO",client);
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/"+client);
        db.update("update documento_comercial set estado='ANULADO', anulado=true where id=?",invoice);
        assertThatThrownBy(()->db.update("update documento_comercial set estado='EMITIDO' where id=?",note))
                .hasStackTraceContaining("factura de origem indisponível ou alterada");
        assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo("RASCUNHO");
        assertThat(db.queryForObject("select count(*) from nc_credito where documento_nc_id=?",Long.class,note)).isZero();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalConcurrentInvoiceCancellationAndNoteEmissionCannotBothSucceed() throws Exception {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        serie="NC26";
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01') on conflict do nothing",serie,serie);
        long invoice=laboratoryCommercialDocument("FT","EMITIDO",client);
        long note=laboratoryCommercialDocument("NC","RASCUNHO",client);
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/"+client);
        var actions=concurrent(
                ()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{db.update("update documento_comercial set estado='EMITIDO' where id=?",note);return "OK";}),
                ()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice);return "OK";})
        );
        assertThat(actions.stream().filter("OK"::equals).count()).isEqualTo(1);
        String invoiceState=db.queryForObject("select estado from documento_comercial where id=?",String.class,invoice);
        String noteState=db.queryForObject("select estado from documento_comercial where id=?",String.class,note);
        assertThat("EMITIDO".equals(invoiceState) && "EMITIDO".equals(noteState)
                || "ANULADO".equals(invoiceState) && "RASCUNHO".equals(noteState)).isTrue();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_REFERENCE_LAB",matches="true")
    void experimentalCancellationAndEmissionRespectBothTransactionOrders() throws Exception {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('FT','FT teste',2,1,1,'FT','FT',9000001) on conflict do nothing");
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('NC','NC teste',2,1,2,'NC') on conflict do nothing");
        serie="NC26";
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FT',?,'Teste',0,'NCTFT','2026-01-01'),('NC',?,'Teste',0,'NCTNC','2026-01-01') on conflict do nothing",serie,serie);
        checkExperimentalOrdering(true,client);
        checkExperimentalOrdering(false,client+100000);
    }

    private void checkExperimentalOrdering(boolean emitFirst,long number) throws Exception {
        long invoice=laboratoryCommercialDocument("FT","EMITIDO",number);
        long note=laboratoryCommercialDocument("NC","RASCUNHO",number);
        db.update("insert into nc_referencia values (?,?,?,'2026-01-01','Correcção')",note,invoice,"FT "+serie+"/"+number);
        var firstUpdated=new CountDownLatch(1); var secondStarted=new CountDownLatch(1);
        var secondPid=new java.util.concurrent.atomic.AtomicInteger();
        var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                if (emitFirst) db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
                else db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice);
                firstUpdated.countDown();
                try { if (!secondStarted.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Segundo pedido não iniciou"); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
                boolean waiting=false;
                for (int attempt=0;attempt<500 && !waiting;attempt++) {
                    waiting=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from pg_stat_activity where pid=? and wait_event_type='Lock')",Boolean.class,secondPid.get()));
                    if (!waiting) try { Thread.sleep(10); }
                    catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
                }
                if (!waiting) throw new IllegalStateException("A segunda transacção não aguardou pelo bloqueio");
                return "OK";
            }));
            var second=pool.submit(()->{
                if (!firstUpdated.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Primeiro pedido não obteve o bloqueio");
                try {
                    return new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
                        secondPid.set(db.queryForObject("select pg_backend_pid()",Integer.class));
                        secondStarted.countDown();
                        if (emitFirst) db.update("update documento_comercial set estado='ANULADO',anulado=true where id=?",invoice);
                        else db.update("update documento_comercial set estado='EMITIDO' where id=?",note);
                        return "OK";
                    });
                } catch (RuntimeException expected) { return expected; }
            });
            assertThat(first.get(20,TimeUnit.SECONDS)).isEqualTo("OK");
            var failure=second.get(20,TimeUnit.SECONDS);
            assertThat(failure).isInstanceOf(RuntimeException.class);
            assertThat((RuntimeException)failure).hasStackTraceContaining(emitFirst
                    ? "Factura com nota de crédito activa não pode ser anulada"
                    : "Emissão da NC recusada: factura de origem indisponível ou alterada");
            assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,invoice)).isEqualTo(emitFirst?"EMITIDO":"ANULADO");
            assertThat(db.queryForObject("select estado from documento_comercial where id=?",String.class,note)).isEqualTo(emitFirst?"EMITIDO":"RASCUNHO");
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalCompensationReplayDoesNotDuplicateCashOrApplication() throws Exception {
        var source=ncDebt("100");
        var target=debt("100");
        long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db);
        var id=UUID.randomUUID();
        long receiptsBefore=db.queryForObject("select count(*) from documento_financeiro",Long.class);
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            Callable<BigDecimal> attempt=()->{
                start.await();
                return new org.springframework.transaction.support.TransactionTemplate(tx)
                        .execute(status->ledger.compensar(id,note,target.pending(),m("60"),"B1_EMISSOR"));
            };
            var first=pool.submit(attempt); var second=pool.submit(attempt); start.countDown();
            assertThat(first.get(15,TimeUnit.SECONDS)).isEqualByComparingTo("60");
            assertThat(second.get(15,TimeUnit.SECONDS)).isEqualByComparingTo("60");
            assertThat(db.queryForObject("select count(*) from nc_compensacao where id=?",Long.class,id)).isEqualTo(1);
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                    .isEqualByComparingTo("40");
            assertThat(db.queryForObject("select count(*) from documento_financeiro",Long.class)).isEqualTo(receiptsBefore);
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalCompensationAndReceiptCannotOverconsumeTheSameDebt() throws Exception {
        var source=ncDebt("100");
        var target=debt("100");
        long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db);
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            var apply=pool.submit(()->{
                start.await();
                try {
                    new org.springframework.transaction.support.TransactionTemplate(tx).execute(status ->
                            ledger.compensar(UUID.randomUUID(),note,target.pending(),m("60"),"B1_EMISSOR"));
                    return true;
                } catch (IllegalArgumentException rejected) { return false; }
            });
            var receipt=pool.submit(()->{
                start.await();
                try { legacy.create(request(target,"50")); return true; }
                catch (com.ar2lda.fac.exception.BadRequestException rejected) { return false; }
            });
            start.countDown();
            boolean applied=apply.get(15,TimeUnit.SECONDS), paid=receipt.get(15,TimeUnit.SECONDS);
            assertThat(applied ^ paid).isTrue();
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                    .isEqualByComparingTo(applied ? "40" : "50");
            assertThat(db.queryForObject("select count(*) from nc_compensacao where documento_nc_id=?",Long.class,note))
                    .isEqualTo(applied ? 1 : 0);
            assertThat(db.queryForObject("select count(*) from linha_documento_financeiro where id_pendente=?",Long.class,target.pending()))
                    .isEqualTo(paid ? 1 : 0);
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalCompensationAndCancellationPreserveBothHistories() throws Exception {
        var source=ncDebt("100");
        var target=debt("100");
        long note=laboratoryCredit(source,"20");
        var receipt=legacy.create(request(target,"30"));
        var ledger=new NotaCreditoLedger(db);
        var pool=Executors.newFixedThreadPool(2);
        var start=new CountDownLatch(1);
        try {
            var apply=pool.submit(()->{
                start.await();
                return new org.springframework.transaction.support.TransactionTemplate(tx).execute(status ->
                        ledger.compensar(UUID.randomUUID(),note,target.pending(),m("20"),"B1_EMISSOR"));
            });
            var cancel=pool.submit(()->{
                start.await();
                try { legacy.anular(receipt.id()); return true; }
                catch (com.ar2lda.fac.exception.BadRequestException rejected) {
                    assertThat(rejected).hasMessageContaining("pendente teve movimentos posteriores"); return false;
                }
            });
            start.countDown();
            assertThat(apply.get(15,TimeUnit.SECONDS)).isEqualByComparingTo("20");
            boolean cancelled=cancel.get(15,TimeUnit.SECONDS);
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                    .isEqualByComparingTo(cancelled ? "80" : "50");
            assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,receipt.id()))
                    .isEqualTo(cancelled);
            assertThat(db.queryForObject("select count(*) from nc_compensacao where documento_nc_id=?",Long.class,note)).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalOneCreditCannotBeConsumedTwiceAcrossDifferentDebts() throws Exception {
        var source=ncDebt("100"); var firstDebt=debt("100"); var secondDebt=debt("100");
        long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db);
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            java.util.function.Function<Debt,Callable<Boolean>> task=debt -> ()->{
                start.await();
                try {
                    new org.springframework.transaction.support.TransactionTemplate(tx).execute(status ->
                            ledger.compensar(UUID.randomUUID(),note,debt.pending(),m("40"),"B1_EMISSOR"));
                    return true;
                } catch (com.ar2lda.fac.exception.BadRequestException rejected) {
                    assertThat(rejected).hasMessageContaining("valores disponíveis"); return false;
                }
            };
            var first=pool.submit(task.apply(firstDebt)); var second=pool.submit(task.apply(secondDebt)); start.countDown();
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
            assertThat(db.queryForObject("select sum(valor) from nc_compensacao where documento_nc_id=?",BigDecimal.class,note))
                    .isEqualByComparingTo("40");
            assertThat(db.queryForObject("select sum(valor_pendente) from pendente where id in (?,?)",BigDecimal.class,
                    firstDebt.pending(),secondDebt.pending())).isEqualByComparingTo("160");
        } finally {pool.shutdownNow();}
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalCompensationRejectsChangedReplayAndRollsBackOnFailure() {
        var source=ncDebt("100"); var target=debt("100"); long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db); var template=new org.springframework.transaction.support.TransactionTemplate(tx);
        var rolledBack=UUID.randomUUID();
        assertThatThrownBy(()->template.execute(status->{
            ledger.compensar(rolledBack,note,target.pending(),m("20"),"B1_EMISSOR");
            throw new IllegalStateException("falha induzida");
        })).hasMessageContaining("falha induzida");
        assertThat(db.queryForObject("select count(*) from nc_compensacao where id=?",Long.class,rolledBack)).isZero();
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                .isEqualByComparingTo("100");
        var accepted=UUID.randomUUID();
        template.execute(status->ledger.compensar(accepted,note,target.pending(),m("20"),"B1_EMISSOR"));
        assertThatThrownBy(()->template.execute(status->ledger.compensar(accepted,note,target.pending(),m("30"),"B1_EMISSOR")))
                .hasMessageContaining("Identificador de pedido já usado");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                .isEqualByComparingTo("80");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="FAC_TEST_NC_LEDGER_LAB",matches="true")
    void experimentalConcurrentSameRequestWithDifferentValuesIsRejected() throws Exception {
        var source=ncDebt("100"); var target=debt("100"); long note=laboratoryCredit(source,"60");
        var ledger=new NotaCreditoLedger(db); var requestId=UUID.randomUUID();
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            java.util.function.Function<String,Callable<Boolean>> task=value -> ()->{
                start.await();
                try {
                    new org.springframework.transaction.support.TransactionTemplate(tx).execute(status ->
                            ledger.compensar(requestId,note,target.pending(),m(value),"B1_EMISSOR"));
                    return true;
                } catch (com.ar2lda.fac.exception.BadRequestException rejected) {
                    assertThat(rejected).hasMessageContaining("Identificador de pedido já usado"); return false;
                }
            };
            var first=pool.submit(task.apply("20")); var second=pool.submit(task.apply("30")); start.countDown();
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
            BigDecimal applied=db.queryForObject("select valor from nc_compensacao where id=?",BigDecimal.class,requestId);
            assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,target.pending()))
                    .isEqualByComparingTo(m("100").subtract(applied));
        } finally {pool.shutdownNow();}
    }


    DocumentoFinanceiroCreateDto valueRequest(java.time.LocalDate value, List<LinhaDocumentoFinanceiroCreateDto> lines) {
        var original=request(LocalDate.of(2026,2,1),lines);
        return new DocumentoFinanceiroCreateDto(original.tipoDocumentoId(),original.serie(),original.dataEmissao(),
            original.clienteId(),original.moedaId(),original.mPagamentoId(),original.dataHoraOperacao(),
            original.emissorId(),original.observacoes(),original.linhas(),value);
    }
    @Test void valueDateDefaultsAndDoesNotChangeCoreEffectOrLegacyBalance() {
        var d=debt("100"); var receipt=legacy.create(request(d,"30"));
        assertThat(receipt.dataValor()).isEqualTo(receipt.dataEmissao());
        assertThat(core.position(scope(),d.position()).available()).isEqualByComparingTo("100");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("70");
    }
    @Test void earlierValueDatePersistsAndDueDateIsIndependent() {
        var d=debt("100");var receipt=legacy.create(valueRequest(LocalDate.of(2026,1,10),List.of(line(d,"30"))));
        assertThat(receipt.dataValor()).isEqualTo(LocalDate.of(2026,1,10));
        assertThat(legacy.getById(receipt.id()).dataValor()).isEqualTo(receipt.dataValor());
    }
    @Test void multipleDebtsUseLatestOriginAndRejectBeforeNumber() {
        var a=debt("100");var b=debt("100");
        db.update("update documento_comercial set data_emissao='2026-01-15' where id=?",b.document());
        assertThatThrownBy(()->legacy.create(valueRequest(LocalDate.of(2026,1,14),List.of(line(a,"10"),line(b,"10"))))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isZero();
        assertThat(legacy.create(valueRequest(LocalDate.of(2026,1,15),List.of(line(a,"10"),line(b,"10")))).linhas()).hasSize(2);
    }
    @Test void valueDateBeforeDebtOrAfterReceiptIsRejectedWithoutNumber() {
        var d=debt("100");
        for(var date:List.of(LocalDate.of(2025,12,31),LocalDate.of(2026,2,2)))
            assertThatThrownBy(()->legacy.create(valueRequest(date,List.of(line(d,"10"))))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isZero();
    }
    @Test void creditorDebtIsRejectedWithoutNumber() {
        var d=debt("100",false);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('VCN','Credor',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador) values('VCN',?,'Teste',0)",serie);
        db.update("update documento_comercial set id_tipo_documento='VCN' where id=?",d.document());
        assertThatThrownBy(()->legacy.create(request(d,"10"))).isInstanceOf(RuntimeException.class);
        assertThat(numerator()).isZero();
    }
    @Test void nonFtDebitUsesSameValueDateRule() {
        var d=debt("100",false);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('VDN','Debito',2,1,1,'ND') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador) values('VDN',?,'Teste',0)",serie);
        db.update("update documento_comercial set id_tipo_documento='VDN' where id=?",d.document());
        assertThat(legacy.create(valueRequest(LocalDate.of(2026,1,10),List.of(line(d,"10")))).dataValor()).isEqualTo(LocalDate.of(2026,1,10));
    }
    @Test void emittedValueDateCannotBeEditedBySqlIncludingNull() {
        var d=debt("100");var r=legacy.create(request(d,"10"));
        assertThatThrownBy(()->db.update("update documento_financeiro set data_valor=null where id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update documento_financeiro set data_valor='2026-01-15' where id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThat(legacy.getById(r.id()).dataValor()).isEqualTo(r.dataEmissao());
    }
    @Test void internalValueDateReplayAndOperationalEffectRemainSeparate() {
        var d=debt("100");var k=key();var req=valueRequest(LocalDate.of(2026,1,10),List.of(line(d,"20")));
        var r=issuer.issue(k,req);assertThat(issuer.issue(k,req).id()).isEqualTo(r.id());
        long op=db.queryForObject("select operation_id from financial_receipt where document_id=?",Long.class,r.id());
        assertThat(queries.operation(scope(),op).financialEffectDate()).contains(r.dataValor());
        assertThatThrownBy(()->issuer.issue(k,valueRequest(LocalDate.of(2026,1,11),List.of(line(d,"20"))))).isInstanceOf(RuntimeException.class);
        assertThat(projections.inspectCutover().operationalActivationPermitted()).isFalse();
    }

    @Test void sqlLineWriterCannotBypassValueDateInEitherConstraintMode() {
        var a=debt("100",false);var b=debt("100",false);
        db.update("update documento_comercial set data_emissao='2026-01-20' where id=?",b.document());
        var r=legacy.create(valueRequest(LocalDate.of(2026,1,10),List.of(line(a,"10"))));
        for(boolean immediate:List.of(false,true)) {
            var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);
            assertThatThrownBy(()->transaction.execute(status->{
                if(immediate) db.execute("SET CONSTRAINTS ALL IMMEDIATE");
                db.update("update linha_documento_financeiro set id_pendente=? where id_documento_financeiro=?",b.pending(),r.id());
                db.execute("SET CONSTRAINTS ALL IMMEDIATE");db.execute("SET CONSTRAINTS ALL DEFERRED");
                return null;
            })).isInstanceOf(RuntimeException.class);
        }
        assertThat(db.queryForObject("select id_pendente from linha_documento_financeiro where id_documento_financeiro=?",Long.class,r.id())).isEqualTo(a.pending());
    }
    @Test void sqlHeaderWriterRequiresValueDateAndUpperLimit() {
        var d=debt("100",false);var r=legacy.create(request(d,"10"));
        for(String value:List.of("NULL","'2026-02-02'::date"))
            assertThatThrownBy(()->db.update("""
                insert into documento_financeiro(id_cliente,id_tipo_documento,serie,numero_documento,data_emissao,id_moeda,
                  id_mpagamento,id_emissor,valor_pagamento_bruto,valor_pagamento_liquido,data_valor)
                select id_cliente,id_tipo_documento,serie,numero_documento+100,data_emissao,id_moeda,
                  id_mpagamento,id_emissor,valor_pagamento_bruto,valor_pagamento_liquido,
                """+value+" from documento_financeiro where id=?",r.id())).isInstanceOf(RuntimeException.class);
    }
    @Test void receiptPreventsChangingOriginChronologyOrNature() {
        var d=debt("100",false);legacy.create(request(d,"10"));
        assertThatThrownBy(()->db.update("update documento_comercial set data_emissao='2026-03-01' where id=?",d.document())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update tipodocumento set sinal_contabilistico=2 where id='BFT'")).isInstanceOf(RuntimeException.class);
    }

    @Test void cancelledReceiptRemainsPrintableAfterSourceInvoiceCancellation() {
        var d=debt("100",false);var receipt=legacy.create(request(d,"10"));
        legacy.anular(receipt.id());
        db.update("update documento_comercial set anulado=true,estado='ANULADO' where id=?",d.document());
        db.update("update documento_financeiro set impresso=true where id=?",receipt.id());
        assertThat(db.queryForObject("select impresso from documento_financeiro where id=?",Boolean.class,receipt.id())).isTrue();
    }

    @Test void nonReceiptPreservesLegacyCreditorSettlementAndSqlUpdates() {
        var d=debt("100",false);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('VNF','Financeiro nao RC',3,1,1,'XX') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('VNF',?,'Teste',0,'VNFAT','2026-01-01')",serie);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('VCR','Credor',2,1,2,'NC') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador) values('VCR',?,'Teste',0)",serie);
        db.update("update documento_comercial set id_tipo_documento='VCR' where id=?",d.document());
        var req=valueRequest(LocalDate.of(2025,1,1),List.of(line(d,"10")));
        var nonRc=new DocumentoFinanceiroCreateDto("VNF",serie,req.dataEmissao(),client,"EUR","B1P",null,"B1_EMISSOR",null,req.linhas(),req.dataValor());
        var r=legacy.create(nonRc);
        assertThat(r.dataValor()).isNull();
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("90");
        db.update("update documento_financeiro set data_valor='2027-01-01' where id=?",r.id());
        db.update("update documento_financeiro set data_valor='2025-01-01',data_emissao='2025-02-01' where id=?",r.id());
        db.update("update linha_documento_financeiro set data_documento='2025-01-01' where id_documento_financeiro=?",r.id());
        db.update("update documento_comercial set data_emissao='2027-01-01' where id=?",d.document());
        assertThat(db.queryForObject("select data_valor::text from documento_financeiro where id=?",String.class,r.id())).isEqualTo("2025-01-01");
    }
    @Test void valuedReceiptPreventsFiscalReclassificationAndRetainsDateGuards() {
        var d=debt("100",false);var r=legacy.create(request(d,"10"));
        assertThatThrownBy(()->db.update("update tipodocumento set codigo_fiscal='XX' where id='BRC'"))
            .hasMessageContaining("Configuração fiscal e financeira bloqueada");
        assertThat(db.queryForObject("select codigo_fiscal from tipodocumento where id='BRC'",String.class)).isEqualTo("RC");
        assertThatThrownBy(()->db.update("update documento_financeiro set data_valor=null where id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update documento_comercial set data_emissao='2026-03-01' where id=?",d.document())).isInstanceOf(RuntimeException.class);
        assertThat(legacy.getById(r.id()).dataValor()).isEqualTo(r.dataEmissao());
    }

    @Test void issuedNonReceiptCannotBeReclassifiedAfterFirstEmission() {
        var d=debt("100",false);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('N1F','Nao RC',3,1,2,'XX') on conflict do nothing");
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('N1F',?,'Teste',0,'N1FAT','2026-01-01')",serie);
        var req=request(d,"10");
        var r=legacy.create(new DocumentoFinanceiroCreateDto("N1F",serie,req.dataEmissao(),client,"EUR","B1P",null,"B1_EMISSOR",null,req.linhas()));
        assertThat(r.dataValor()).isNull();
        // Non-RC SQL writes of this field remain legal: this is not an impossible RC fixture.
        db.update("update documento_financeiro set data_valor='2026-01-15' where id=?",r.id());
        assertThatThrownBy(()->db.update("update tipodocumento set codigo_fiscal='RC' where id='N1F'"))
            .hasMessageContaining("Configuração fiscal e financeira bloqueada");
        assertThatThrownBy(()->db.update("update tipodocumento set codigo_fiscal='YY' where id='N1F'"))
            .hasMessageContaining("Configuração fiscal e financeira bloqueada");
        assertThat(db.queryForObject("select codigo_fiscal from tipodocumento where id='N1F'",String.class)).isEqualTo("XX");
    }

    @Test void fiscalReclassificationWithoutValuedDocumentsRemainsAllowed() {
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal) values('N1U','Sem documentos',3,1,2,'XX') on conflict do nothing");
        db.update("update tipodocumento set codigo_fiscal='RC' where id='N1U'");
        db.update("update tipodocumento set codigo_fiscal='XX' where id='N1U'");
        assertThat(db.queryForObject("select codigo_fiscal from tipodocumento where id='N1U'",String.class)).isEqualTo("XX");
    }

    long receiptOperation(long document) {
        return db.queryForObject("select operation_id from financial_receipt where document_id=?",Long.class,document);
    }
    FinancialReceiptReversal.Result cancelUnreceived(String k,long document) {
        return reverser.cancelUnreceived(scope(),k,document,"Incorrect receipt","Verified: payment did not occur","B1_EMISSOR");
    }
    @Test void f2EffectUsesValueDateAndTechnicalOperationRemainsSeparate() {
        var d=debt("100");var value=LocalDate.of(2026,1,10);
        var r=issuer.issue(key(),valueRequest(value,List.of(line(d,"30"))));
        var op=queries.operation(scope(),receiptOperation(r.id()));
        assertThat(op.financialEffectDate()).contains(value);
        assertThat(op.operationAt()).contains(db.queryForObject("select momento_emissao from documento_financeiro where id=?",java.sql.Timestamp.class,r.id()).toInstant());
        assertThat(op.financialDocument().orElseThrow().issueDate()).isEqualTo(LocalDate.of(2026,2,1));
        assertThat(op.financialDocument().orElseThrow().valueDate()).isEqualTo(value);
        assertThat(op.recordedAt().atOffset(java.time.ZoneOffset.UTC).toLocalDate()).isAfter(value);
        assertThat(queries.balanceAt(scope(),LocalDate.of(2025,12,31)).openDebt()).isZero();
        assertThat(queries.balanceAt(scope(),value.minusDays(1)).openDebt()).isEqualByComparingTo("100");
        assertThat(queries.balanceAt(scope(),value).openDebt()).isEqualByComparingTo("70");
        assertThat(queries.balanceAt(scope(),r.dataEmissao()).openDebt()).isEqualByComparingTo("70");
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("100");
        assertThat(projections.inspectCutover().operationalActivationPermitted()).isFalse();
    }
    @Test void t1ReversalRestoresOnlyOriginalAllocationsAndHasOriginalValueDate() {
        var a=debt("100");var b=debt("50");var date=LocalDate.of(2026,1,10);
        var r=issuer.issue(key(),valueRequest(date,List.of(line(a,"30"),line(b,"20"))));
        issuer.issue(key(),valueRequest(date.plusDays(1),List.of(line(a,"10"))));
        var result=cancelUnreceived(key(),r.id());
        var reverse=queries.operation(scope(),result.reversalOperationId());
        assertThat(reverse.financialEffectDate()).contains(date);
        assertThat(reverse.operationAt()).contains(db.queryForObject("select occurred_at from financial_receipt_reversal where document_id=?",java.sql.Timestamp.class,r.id()).toInstant());
        assertThat(reverse.financialDocument().orElseThrow().documentId()).isEqualTo(r.id());
        assertThat(reverse.recordedAt().atOffset(java.time.ZoneOffset.UTC).toLocalDate()).isAfter(date);
        assertThat(reverse.reverseOfOperationId()).isEqualTo(receiptOperation(r.id()));
        assertThat(reverse.components()).singleElement().satisfies(c->{
            assertThat(c.kind()).isEqualTo(FinancialQueries.ComponentKind.CASH_OUT);
            assertThat(c.reversal()).isTrue();assertThat(c.reverseOfComponentId()).isNotNull();
            assertThat(c.amount()).isEqualByComparingTo("50");
        });
        assertThat(queries.position(scope(),a.position()).residual()).isEqualByComparingTo("90");
        assertThat(queries.position(scope(),b.position()).residual()).isEqualByComparingTo("50");
        assertThat(queries.balanceAt(scope(),date).openDebt()).isEqualByComparingTo("150");
        assertThat(queries.balanceAt(scope(),date.plusDays(1)).openDebt()).isEqualByComparingTo("140");
        assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,r.id())).isTrue();
        assertThat(db.queryForObject("select count(*) from financial_allocation where operation_id=? and effect='RESTORE' and reverse_of is not null",Long.class,result.reversalOperationId())).isEqualTo(2);
        assertThatThrownBy(()->legacy.anular(r.id())).isInstanceOf(RuntimeException.class);
    }
    @Test void cancellationReplayAndDifferentRequestCannotDuplicateReversal() throws Exception {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));String k=key();
        var outcomes=concurrent(()->cancelUnreceived(k,r.id()),()->cancelUnreceived(k,r.id()));
        assertThat(outcomes).allMatch(FinancialReceiptReversal.Result.class::isInstance);
        assertThat(outcomes.get(0)).isEqualTo(outcomes.get(1));
        assertThat(cancelUnreceived(k,r.id())).isEqualTo(outcomes.get(0));
        assertThatThrownBy(()->cancelUnreceived(key(),r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->reverser.cancelUnreceived(scope(),k,r.id(),"Changed","Different evidence","B1_EMISSOR")).isInstanceOf(RuntimeException.class);
        assertThat(db.queryForObject("select count(*) from financial_operation where reverse_of=?",Long.class,receiptOperation(r.id()))).isEqualTo(1);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("100");
    }
    @Test void competingCancellationKeysAllowExactlyOneAct() throws Exception {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        var outcomes=concurrent(()->cancelUnreceived(key(),r.id()),()->cancelUnreceived(key(),r.id()));
        assertThat(outcomes.stream().filter(FinancialReceiptReversal.Result.class::isInstance).count()).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from financial_receipt_reversal where document_id=?",Long.class,r.id())).isEqualTo(1);
    }
    @Test void dv09AtomicReplacementCorrectsAmountWithoutDoubleCashOrSettlement() {
        var d=debt("1000");var date=LocalDate.of(2026,1,10);
        var r=issuer.issue(key(),valueRequest(date,List.of(line(d,"30"))));String k=key();
        var replacement=valueRequest(date,List.of(line(d,"300")));
        var result=reverser.replace(scope(),k,r.id(),"Correct amount 30 to 300","Actual payment 300 verified","B1_EMISSOR",replacement);
        assertThat(reverser.replace(scope(),k,r.id(),"Correct amount 30 to 300","Actual payment 300 verified","B1_EMISSOR",replacement)).isEqualTo(result);
        assertThat(numerator()).isEqualTo(2);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("700");
        assertThat(queries.balanceAt(scope(),date).openDebt()).isEqualByComparingTo("700");
        assertThat(db.queryForObject("select sum(case c.kind when 'CASH_IN' then c.amount else -c.amount end) from financial_component c join financial_operation op on op.id=c.operation_id where op.cliente_id=?",BigDecimal.class,client)).isEqualByComparingTo("300");
        assertThat(db.queryForObject("select data_valor from documento_financeiro where id=?",LocalDate.class,result.replacementDocumentId())).isEqualTo(date);
    }
    @Test void failedReplacementRollsBackActReversalAndNumbering() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        assertThatThrownBy(()->reverser.replace(scope(),key(),r.id(),"Correction","Verified amount","B1_EMISSOR",request(d,"101"))).isInstanceOf(RuntimeException.class);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
        assertThat(numerator()).isEqualTo(1);
        assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,r.id())).isFalse();
        assertThat(db.queryForObject("select count(*) from financial_operation where reverse_of=?",Long.class,receiptOperation(r.id()))).isZero();
        assertThat(db.queryForObject("select count(*) from financial_receipt_reversal where document_id=?",Long.class,r.id())).isZero();
    }
    @Test void replacementLaterValueDateChangesOnlyRectifiedHistory() {
        var d=debt("100");var date=LocalDate.of(2026,1,10);
        var r=issuer.issue(key(),valueRequest(date,List.of(line(d,"30"))));
        reverser.replace(scope(),key(),r.id(),"Date correction","Payment verified on 12 January","B1_EMISSOR",valueRequest(date.plusDays(2),List.of(line(d,"30"))));
        assertThat(queries.balanceAt(scope(),date).openDebt()).isEqualByComparingTo("100");
        assertThat(queries.balanceAt(scope(),date.plusDays(2)).openDebt()).isEqualByComparingTo("70");
    }
    @Test void directSqlCannotCommitOrphanReversalInEitherConstraintMode() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        for(boolean immediate:List.of(false,true)) {
            var transaction=new org.springframework.transaction.support.TransactionTemplate(tx);
            assertThatThrownBy(()->transaction.execute(status->{
                long op=db.queryForObject("insert into financial_operation(empresa_id,cliente_id,moeda_id,kind,request_key,request_payload,actor,reason,reverse_of) values(1,?,'EUR','REVERSE',?,'SQL','B1_EMISSOR','SQL',?) returning id",Long.class,client,key(),receiptOperation(r.id()));
                db.update("insert into financial_allocation(operation_id,position_id,empresa_id,cliente_id,moeda_id,amount,effect,reverse_of) select ?,position_id,empresa_id,cliente_id,moeda_id,amount,'RESTORE',id from financial_allocation where operation_id=?",op,receiptOperation(r.id()));
                db.update("update financial_position set available=available+30 where id=?",d.position());
                db.update("insert into financial_component(operation_id,kind,amount,reversed,reverse_of) select ?,'CASH_OUT',amount,true,id from financial_component where operation_id=?",op,receiptOperation(r.id()));
                if(immediate) { db.execute("SET CONSTRAINTS ALL IMMEDIATE");db.execute("SET CONSTRAINTS ALL DEFERRED"); }
                return null;
            })).isInstanceOf(RuntimeException.class);
        }
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
        assertThat(db.queryForObject("select count(*) from financial_operation where reverse_of=?",Long.class,receiptOperation(r.id()))).isZero();
    }
    @Test void reversalActAndReferencesCannotBeForgedOrEditedBySql() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        assertThatThrownBy(()->db.update("insert into financial_receipt_reversal(document_id,operation_id,money_treatment,request_payload,evidence,actor) values(?,?,'NOT_RECEIVED','fake','fake','B1_EMISSOR')",r.id(),receiptOperation(r.id()))).isInstanceOf(RuntimeException.class);
        var result=cancelUnreceived(key(),r.id());
        assertThatThrownBy(()->db.update("update financial_receipt_reversal set evidence='changed' where document_id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("delete from financial_receipt_reversal where document_id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update documento_financeiro set anulado=false where id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->db.update("update documento_financeiro set data_valor='2026-01-15' where id=?",r.id())).isInstanceOf(RuntimeException.class);
        assertThat(queries.operation(scope(),result.reversalOperationId()).financialEffectDate()).contains(r.dataValor());
    }
    @Test void cancellationRejectsMissingMoneyEvidenceAndWrongScope() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        assertThatThrownBy(()->reverser.cancelUnreceived(scope(),key(),r.id(),"Reason"," ","B1_EMISSOR")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->reverser.cancelUnreceived(new FinancialCore.Scope(1,client+10000,"EUR"),key(),r.id(),"Reason","Evidence","B1_EMISSOR")).isInstanceOf(RuntimeException.class);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
    }

    @Test void reversalCannotBeExtendedAfterEarlyConstraintChecksAndRollbackIsIntegral() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            var result=cancelUnreceived(key(),r.id());
            db.execute("SET CONSTRAINTS ALL IMMEDIATE");db.execute("SET CONSTRAINTS ALL DEFERRED");
            db.update("insert into financial_component(operation_id,kind,amount) values(?,'DISCOUNT',1)",result.reversalOperationId());
            return null;
        })).rootCause().hasMessageContaining("Cannot append to a receipt-bound financial operation");
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
        assertThat(db.queryForObject("select anulado from documento_financeiro where id=?",Boolean.class,r.id())).isFalse();
    }
    @Test void concurrentCancellationAndIssuePreserveIndependentConsumption() throws Exception {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        var outcomes=concurrent(()->cancelUnreceived(key(),r.id()),()->issuer.issue(key(),request(d,"20")));
        assertThat(outcomes).noneMatch(Exception.class::isInstance);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("80");
        assertThat(queries.balanceAt(scope(),r.dataValor()).openDebt()).isEqualByComparingTo("80");
    }
    @Test void concurrentReplacementsWithOppositeLineOrderUseSameLockOrder() throws Exception {
        var a=debt("100");var b=debt("100");
        var first=issuer.issue(key(),request(LocalDate.of(2026,2,1),List.of(line(a,"10"),line(b,"10"))));
        var second=issuer.issue(key(),request(LocalDate.of(2026,2,1),List.of(line(b,"10"),line(a,"10"))));
        var outcomes=concurrent(
            ()->reverser.replace(scope(),key(),first.id(),"Correction","Verified 40","B1_EMISSOR",request(LocalDate.of(2026,2,1),List.of(line(a,"20"),line(b,"20")))),
            ()->reverser.replace(scope(),key(),second.id(),"Correction","Verified 40","B1_EMISSOR",request(LocalDate.of(2026,2,1),List.of(line(b,"20"),line(a,"20")))));
        assertThat(outcomes).allMatch(FinancialReceiptReversal.Result.class::isInstance);
        assertThat(queries.balance(scope()).openDebt()).isEqualByComparingTo("120");
        assertThat(numerator()).isEqualTo(4);
    }

    @Test void replacementOmittedValueDatePreservesOriginalAndReplaysExplicitEquivalent() {
        var d=debt("100");var date=LocalDate.of(2026,1,10);var k=key();
        var r=issuer.issue(key(),valueRequest(date,List.of(line(d,"30"))));
        var result=reverser.replace(scope(),k,r.id(),"Correction","Payment verified","B1_EMISSOR",request(d,"30"));
        assertThat(db.queryForObject("select data_valor from documento_financeiro where id=?",LocalDate.class,result.replacementDocumentId())).isEqualTo(date);
        assertThat(reverser.replace(scope(),k,r.id(),"Correction","Payment verified","B1_EMISSOR",valueRequest(date,List.of(line(d,"30"))))).isEqualTo(result);
        assertThat(numerator()).isEqualTo(2);
    }
    @Test void replacementCannotBeCancelledBeforeItsAtomicTransactionCommits() {
        var d=debt("100");var r=issuer.issue(key(),request(d,"30"));
        assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            var result=reverser.replace(scope(),key(),r.id(),"Correction","Payment verified","B1_EMISSOR",request(d,"30"));
            db.execute("SET CONSTRAINTS ALL IMMEDIATE");db.execute("SET CONSTRAINTS ALL DEFERRED");
            cancelUnreceived(key(),result.replacementDocumentId());return null;
        })).rootCause().hasMessageContaining("Atomic replacement must leave an active substitute");
        assertThat(numerator()).isEqualTo(1);
        assertThat(queries.position(scope(),d.position()).residual()).isEqualByComparingTo("70");
    }

    @Test void historyRefusesCancelledInvoiceWithReversedCreation() {
        var d=debt("100");var date=LocalDate.of(2026,2,1);
        assertThat(queries.balanceAt(scope(),date).openDebt()).isEqualByComparingTo("100");
        long creation=queries.position(scope(),d.position()).creationOperationId();
        new org.springframework.transaction.support.TransactionTemplate(tx).execute(status->{
            core.reverse(scope(),key(),creation,"Existing FT cancellation","B1_EMISSOR");
            db.update("update documento_comercial set anulado=true,estado='ANULADO' where id=?",d.document());
            return null;
        });
        assertThat(queries.position(scope(),d.position()).state()).isEqualTo(FinancialQueries.State.CANCELLED);
        assertThatThrownBy(()->queries.balanceAt(scope(),date))
            .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("TUULI-FIN-TIME-001");
    }
    @Test void historyRefusesGenericSettlementEvenWhenInvoiceOriginHasKnownDate() {
        var d=debt("100");var date=LocalDate.of(2026,2,1);
        assertThat(queries.balanceAt(scope(),date).openDebt()).isEqualByComparingTo("100");
        long op=core.settle(scope(),key(),new FinancialCore.Settlement(List.of(new FinancialCore.Part(d.position(),m("10"))),m("10"),m("0"),m("0")),"B1_EMISSOR");
        assertThat(queries.position(scope(),d.position()).financialEffectDate()).contains(LocalDate.of(2026,1,1));
        assertThat(queries.operation(scope(),op).financialEffectDate()).isEmpty();
        assertThatThrownBy(()->queries.balanceAt(scope(),date))
            .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("TUULI-FIN-TIME-001");
    }


    @Test void issuerSnapshotSurvivesCompanyChangeAndNewReceiptUsesNewCompany() {
        var d=debt("100",false);
        var oldName=db.queryForObject("select nome from empresa where id=1",String.class);
        var oldAddress=db.queryForObject("select morada from empresa where id=1",String.class);
        try {
            var first=legacy.create(request(d,"10"));
            var before=new org.springframework.transaction.support.TransactionTemplate(tx).execute(st -> legacy.getImpressao(first.id()).empresa());
            db.update("update empresa set nome=?,morada=? where id=1","Emitente de ensaio alterado","Rua alterada");
            var after=new org.springframework.transaction.support.TransactionTemplate(tx).execute(st -> legacy.getImpressao(first.id()).empresa());
            assertThat(after.nome()).isEqualTo(before.nome());
            assertThat(after.morada()).isEqualTo(before.morada());
            var second=legacy.create(request(d,"10"));
            var next=new org.springframework.transaction.support.TransactionTemplate(tx).execute(st -> legacy.getImpressao(second.id()).empresa());
            assertThat(next.nome()).isEqualTo("Emitente de ensaio alterado");
            assertThat(next.morada()).isEqualTo("Rua alterada");
        } finally {db.update("update empresa set nome=?,morada=? where id=1",oldName,oldAddress);}
    }
    @Test void failedLegacyEmissionRollsBackReceiptSnapshotDebtAndNumerator() {
        var d=debt("100",false);long docs=count("documento_financeiro");long snapshots=db.queryForObject("select count(*) from documento_financeiro where emitente_snapshot_json is not null",Long.class);long number=numerator();
        doThrow(new IllegalStateException("falha sintetica depois da persistencia")).when(audit).registarComo(any(),anyString(),anyLong(),any(),any(),anyString(),anyString(),anyString());
        try {assertThatThrownBy(()->legacy.create(request(d,"10"))).hasMessageContaining("falha sintetica");}
        finally {reset(audit);}
        assertThat(count("documento_financeiro")).isEqualTo(docs);
        assertThat(db.queryForObject("select count(*) from documento_financeiro where emitente_snapshot_json is not null",Long.class)).isEqualTo(snapshots);
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,d.pending())).isEqualByComparingTo("100");
        assertThat(numerator()).isEqualTo(number);
    }
    @Test void savedIssuerSnapshotIsImmutableAtDatabaseLevel() {
        var d=debt("100",false);var receipt=legacy.create(request(d,"10"));
        assertThatThrownBy(()->db.update("update documento_financeiro set emitente_snapshot_json=? where id=?","{}",receipt.id())).hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class).hasStackTraceContaining("Identidade histórica do emitente do documento financeiro é imutável");
        String issuerName = new org.springframework.transaction.support.TransactionTemplate(tx).execute(st -> legacy.getImpressao(receipt.id()).empresa().nome());
        assertThat(issuerName).isNotBlank();
    }
    @Test void historicalReceiptWithoutIssuerEvidenceIsNotReprinted() {
        long id=db.queryForObject("""
            insert into documento_financeiro(id_cliente,id_tipo_documento,serie,numero_documento,data_emissao,id_moeda,
              valor_pagamento_bruto,valor_desconto_financeiro,valor_pagamento_liquido,id_mpagamento,data_hora_operacao,
              id_emissor,momento_emissao,anulado,impresso,data_valor)
            values(?,'BRC',?,900,'2026-02-01','EUR',10,0,10,'B1P',now(),'B1_EMISSOR',now(),false,false,'2026-02-01') returning id
            """,Long.class,client,serie);
        assertThatThrownBy(()->legacy.getImpressao(id)).isInstanceOf(com.ar2lda.fac.exception.ConflictException.class)
            .hasMessageContaining("identidade histórica do emitente não comprovada");
        assertThat(db.queryForObject("select emitente_snapshot_json from documento_financeiro where id=?",String.class,id)).isNull();
        String report = new org.springframework.transaction.support.TransactionTemplate(tx).execute(st -> legacy.getDiagnosticoHtml(id));
        assertThat(report).contains("Identidade histórica do emitente não comprovada");
    }
}
