package com.ar2lda.fac.financial;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.List;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.jdbc.core.JdbcTemplate;
import com.ar2lda.fac.model.Utilizador;
import com.ar2lda.fac.repository.UtilizadorRepository;
import com.ar2lda.fac.service.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

/** A base dedicada termina em _test; cria uma aplicação histórica com as guardas V41 activas. */
@SpringBootTest(properties="spring.flyway.target=41")
class NotaCreditoUpgradeIntegrationTests {
    @Autowired javax.sql.DataSource dataSource;
    @Autowired JdbcTemplate db;
    @Autowired org.springframework.transaction.PlatformTransactionManager tx;
    @Autowired UtilizadorRepository users;
    @Autowired PendenteService pendenteService;
    @Autowired ListagensService listagensService;
    @Autowired com.ar2lda.fac.reporting.pendentes.PendentesPdfExporter pendentesPdf;
    @Autowired com.ar2lda.fac.reporting.pendentes.PendentesExcelExporter pendentesExcel;
    @Autowired com.ar2lda.fac.reporting.extrato.ExtratoClientePdfExporter extratoPdf;
    @Autowired com.ar2lda.fac.reporting.extrato.ExtratoClienteExcelExporter extratoExcel;
    long client; String serie;
    static BigDecimal m(String value) { return new BigDecimal(value); }
    String key() { return UUID.randomUUID().toString(); }

    @Test void migrateV41AppliedCreditPreservesDebtAndConsumedValue() throws Exception {
        assertThat(db.queryForObject("select version::int from flyway_schema_history where success order by installed_rank desc limit 1",Integer.class)).isEqualTo(41);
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
        long original=laboratoryLine(invoice,article,tax), line=laboratoryLine(note,article,tax);
        db.update("update linha_documento_comercial set artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=100,valor_imposto=23,total_linha=123,fiscal_tratamento_liquidacao='NORMAL' where id=?",article,tax,original);
        db.update("update linha_documento_comercial set quantidade=.3,valor_bruto=30,valor_linha=30,artigo_codigo=?,tipo_taxa_iva_codigo=?,base_tributavel=30,valor_imposto=6.9,total_linha=36.9 where id=?",article,tax,line);
        db.update("insert into nc_linha_origem_rascunho values (?,?,?)",note,line,original);
        new TransactionTemplate(tx).executeWithoutResult(status -> {
            db.update("insert into demo_saft_signature_evidence(documento_id,numero_documento,key_version,public_key,signed_bytes,signature,line_facts,envelope,envelope_signature) values (?,?,'1',decode('00','hex'),decode('00','hex'),decode('00','hex'),'[]'::jsonb,decode('00','hex'),decode('00','hex'))",note,noteNumber);
            db.update("update documento_comercial set estado='EMITIDO',qr_payload_version='TUULI-DEMO-1',qr_payload=? where id=?","TUULI-DEMO-1\n{\"signature\":\"AA==\"}",note);
            new NotaCreditoLedger(db).registarCredito(note,invoice);
            db.update("insert into nc_aplicacao_origem values (?,?,36.9,123,86.1)",note,pending);
        });
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("86.10");
        var flyway=Flyway.configure().dataSource(dataSource).target("42").cleanDisabled(true).load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(db.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending)).isEqualByComparingTo("86.10");
        assertThat(db.queryForObject("select valor from nc_aplicacao_origem where documento_nc_id=?",BigDecimal.class,note)).isEqualByComparingTo("36.90");
        // A versão actual consulta também as tabelas introduzidas depois da V42.
        var finalVersion=Flyway.configure().dataSource(dataSource).target("44").cleanDisabled(true).load();
        assertThat(finalVersion.migrate().migrationsExecuted).isEqualTo(2);
        assertThat(pendenteService.diagnosticoContaCorrenteCliente(client).totais().getFirst().creditoDisponivel()).isEqualByComparingTo("0");
        assertThat(listagensService.pendentes(java.util.List.of(client)).totais().recebido()).isEqualByComparingTo("0");
        assertThat(pendenteService.diagnosticoContaCorrenteCliente(client).totais().getFirst().saldoLiquido()).isEqualByComparingTo("86.10");
        verificarExportacoesNc("86.10","0.00","86.10");
        assertThatThrownBy(()->new TransactionTemplate(tx).execute(status -> new NotaCreditoLedger(db).compensar(UUID.randomUUID(),note,pending,m("0.01"),"B1_EMISSOR"))).isInstanceOf(RuntimeException.class);
        assertThat(db.queryForObject("select count(*) from nc_compensacao where documento_nc_id=?",Long.class,note)).isZero();
    }
    @BeforeEach void fixture() {
        db.update("insert into codpostal(id,nome) values('1000-020','Lisboa') on conflict do nothing");
        db.update("insert into transporte(id,nome) values('B1T','Teste') on conflict do nothing");
        db.update("insert into armazem(id,nome,morada,id_codpostal,localidade,id_pais) values('B1A','Teste','Rua','1000-020','Lisboa','PT') on conflict do nothing");
        db.update("insert into mpagamento(id,nome) values('B1P','Teste') on conflict do nothing");
        db.update("insert into empresa(id,nome,nif,morada,id_codpostal,localidade,id_pais,capital_social,matricula_registo_comercial,cae,descricao_cae,email) values(1,'Teste','500000000','Rua','1000-020','Lisboa','PT',0,'Registo','00000','Teste','b1@fac.test') on conflict do nothing");
        com.ar2lda.fac.testinfra.GovernedTypeFixtures.publishSynthetic(db);
        db.update("insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision) values('BFT','FT Teste',2,1,1,'FT','FT',9000001),('BRC','RC Teste',3,1,2,'RC',null,null) on conflict do nothing");
        if(users.findById("B1_EMISSOR").isEmpty()) users.save(new Utilizador("B1_EMISSOR","Teste","b1@fac.test","$2a$10$123456789012345678901uZVXKMcIlbsK8PL5kN1l4I2zxIlW85ee",false));
        client=db.queryForObject("select nextval('cliente_id_seq')",Long.class);
        db.update("insert into cliente(id,nome,morada,id_codpostal,nif,id_moeda,id_riva,id_transporte,id_pais) values(?,'Teste','Rua','1000-020',?,'EUR','CON','B1T','PT')",client,Long.toString(900000000+client));
        serie=key().substring(0,8);
        db.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('BRC',?,'Teste',0,'B1RC','2026-01-01'),('BFT',?,'Teste',0,'B1FT','2026-01-01')",serie,serie);
    }

    long laboratoryLine(long document,String article,String tax) {
        return db.queryForObject("""
                insert into linha_documento_comercial(id_documento_comercial,numero_linha,id_artigo,descricao,quantidade,
                preco_unitario,valor_bruto,tipo_desconto,desconto,valor_desconto,valor_linha,id_tipo_taxa_iva,percentagem_iva)
                values (?,1,?,'Teste',1,100,100,'VALOR',0,0,100,?,23) returning id
                """,Long.class,document,article,tax);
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


}
