package com.ar2lda.fac.demo;

import com.ar2lda.fac.controller.dto.*;
import com.ar2lda.fac.model.*;
import com.ar2lda.fac.repository.*;
import com.ar2lda.fac.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DemoScenarioService {
    private final DataSource dataSource;
    private final PasswordEncoder passwordEncoder;
    private final UtilizadorRepository utilizadorRepository;
    private final DocumentoComercialCriacaoService criacaoService;
    private final DocumentoComercialService documentoService;
    private final LinhaDocumentoComercialService linhaService;
    private final DocumentoFinanceiroService financeiroService;
    private final PendenteRepository pendenteRepository;
    private final AuditoriaService auditoriaService;
    private final DemoScenarioCheckService checkService;
    private final EntityManager entityManager;
    private final PlatformTransactionManager transactionManager;

    @Value("${fac.demo.password-admin:}") private String adminPassword;
    @Value("${fac.demo.password-operador:}") private String operadorPassword;
    @Value("${fac.demo.password-consulta:}") private String consultaPassword;
    @Value("${fac.demo.expected-database:fac_demo}") private String expectedDatabase;
    @Value("${fac.demo.reset-authorized:false}") private boolean resetAuthorized;
    @Value("${fac.demo.saft.synthetic-catalog:false}") private boolean syntheticSaftCatalog;
    @Value("${fac.demo.fr.enabled:false}") private boolean syntheticFr;
    @Value("${fac.demo.nc.enabled:false}") private boolean syntheticNc;
    @Value("${fac.demo.master-only:false}") private boolean masterOnly;
    @Value("${fac.demo.resume-interrupted-seed:false}") private boolean resumeInterruptedSeed;

    @Transactional(propagation = Propagation.NEVER)
    public DemoScenarioCheckService.DemoCheckReport seedAndValidate() {
        var transactions = new TransactionTemplate(transactionManager);
        try {
            if (!masterOnly && utilizadorRepository.existsById("admin.demo")) {
                String database = new JdbcTemplate(dataSource).queryForObject("select current_database()", String.class);
                DemoResetSafety.validate(database, expectedDatabase, resetAuthorized);
                requirePasswords();
                if (!resumeInterruptedSeed || pendingSeedCancellation() == null) {
                    return DemoScenarioCheckService.DemoCheckReport.empty(database, true,
                            java.util.List.of("Instalação existente preservada; cenário inicial não foi revalidado"));
                }
            }
            Long cancellationId = transactions.execute(status -> seed());
            if (masterOnly) return transactions.execute(status -> {
                var jdbc = new JdbcTemplate(dataSource);
                Long movements = jdbc.queryForObject("select (select count(*) from documento_comercial) + (select count(*) from documento_financeiro) + (select count(*) from pendente)", Long.class);
                Long series = jdbc.queryForObject("select count(*) from serie where id_tipo_documento='FT' and serie='DEMO26' and numerador=0", Long.class);
                if (movements == null || movements != 0 || series == null || series != 1)
                    throw new IllegalStateException("Preparação limpa recusada: movimentos existentes ou série FT indisponível");
                long users = jdbc.queryForObject("select count(*) from utilizador", Long.class);
                long clients = jdbc.queryForObject("select count(*) from cliente", Long.class);
                long articles = jdbc.queryForObject("select count(*) from artigo", Long.class);
                long allSeries = jdbc.queryForObject("select count(*) from serie", Long.class);
                return new DemoScenarioCheckService.DemoCheckReport("fac_demo", true, users, clients, articles, allSeries,
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, java.util.List.of());
            });
            return transactions.execute(status -> {
                if (cancellationId != null) {
                    Long expectedId = pendingSeedCancellation();
                    if (!cancellationId.equals(expectedId)) {
                        throw new IllegalStateException("Retoma demo recusada: identificação da factura a anular alterou-se");
                    }
                    authenticateDemoAdmin();
                    documentoService.anular(cancellationId, new AnularDocumentoRequest("Documento emitido por duplicacao operacional"));
                    entityManager.flush();
                }
                return checkService.validate();
            });
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Long seed() {
        String actualDatabase = new JdbcTemplate(dataSource).queryForObject("select current_database()", String.class);
        DemoResetSafety.validate(actualDatabase, expectedDatabase, resetAuthorized);
        requirePasswords();
        if (syntheticNc && !syntheticSaftCatalog) {
            throw new IllegalStateException("A nota de crédito demo exige o catálogo SAF-T sintético");
        }
        if (masterOnly) {
            var movements = new JdbcTemplate(dataSource).queryForObject("select (select count(*) from documento_comercial) + (select count(*) from documento_financeiro) + (select count(*) from pendente)", Long.class);
            if (movements == null || movements != 0) throw new IllegalStateException("Preparação limpa recusada: base contém movimentos");
        }
        if (utilizadorRepository.existsById("admin.demo")) return masterOnly ? null : pendingSeedCancellation();
        var existingHistory = new JdbcTemplate(dataSource).queryForObject(
                "select exists (select 1 from documento_comercial) or exists (select 1 from documento_financeiro)", Boolean.class);
        if (Boolean.TRUE.equals(existingHistory)) {
            throw new IllegalStateException("Preparação demo recusada: a base já contém histórico documental ou financeiro");
        }
        if (syntheticSaftCatalog) {
            var jdbc=new JdbcTemplate(dataSource);
            String definition="""
                {"schemaVersion":1,"fiscalCode":"FT","revision":9000101,"semantics":{"allowedConfigurations":[{"codigoFiscal":"FT","areaGestao":2,"entidade":1,"sinalContabilistico":1,"liquidacaoImediata":false}]}}
                """;
            jdbc.update("insert into fiscal_catalog_revision(fiscal_code,revision,definition) values('FT',9000101,?::jsonb)",definition);
            jdbc.update("""
                insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,liquidacao_imediata,
                    codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision)
                values('FT','Fatura',2,1,1,false,'FT','FT',9000101)
                """);
            if (syntheticFr) {
                String fr="""
                    {"schemaVersion":2,"fiscalCode":"FT","revision":9000102,"semantics":{"specialization":"FR","externalType":"FR","documentLabel":"Fatura-recibo","allowedConfigurations":[{"codigoFiscal":"FT","areaGestao":2,"entidade":1,"sinalContabilistico":1,"liquidacaoImediata":true}]}}
                    """;
                jdbc.update("insert into fiscal_catalog_revision(fiscal_code,revision,definition) values('FT',9000102,?::jsonb)",fr);
                jdbc.update("""
                    insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,liquidacao_imediata,
                        codigo_fiscal,fiscal_catalog_code,fiscal_catalog_revision)
                    values('FRE','Fatura-recibo',2,1,1,true,'FT','FT',9000102)
                    """);
            }
        }
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource("demo/demo-base.sql"));
        populator.execute(dataSource);
        if (syntheticSaftCatalog && syntheticFr) {
            var jdbc=new JdbcTemplate(dataSource);
            jdbc.update("insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at) values('FRE','FR26','Serie FR exclusivamente sintetica',0,'DEMO-FRE','2026-01-01')");
            jdbc.update("insert into mpagamento(id,nome) values('CCD','Cartão de crédito (demo)')");
        }
        if (syntheticSaftCatalog && syntheticNc) {
            var jdbc = new JdbcTemplate(dataSource);
            jdbc.update("""
                insert into tipodocumento(id,descricao,area_gestao,entidade,sinal_contabilistico,liquidacao_imediata,codigo_fiscal)
                values('NC','Nota de credito sintetica',2,1,2,false,'NC')
                """);
            jdbc.update("""
                insert into serie(id_tipo_documento,serie,nome,numerador,codigo_at,data_codigo_at)
                values('NC','NC26','Serie NC sintetica',0,'DEMO-NC','2026-01-01')
                """);
        }
        utilizadorRepository.deleteById("DEMO");
        saveUser("admin.demo", "Administrador Demo", "admin@fac.demo", adminPassword, PapelUtilizador.ADMINISTRADOR);
        saveUser("operador.demo", "Operador Demo", "operador@fac.demo", operadorPassword, PapelUtilizador.OPERADOR);
        saveUser("consulta.demo", "Consulta Demo", "consulta@fac.demo", consultaPassword, PapelUtilizador.CONSULTA);

        if (masterOnly) return null;
        Utilizador admin = utilizadorRepository.findById("admin.demo").orElseThrow();
        auditoriaService.registarComo(TipoAuditoriaEvento.LOGIN_SUCESSO, "UTILIZADOR", admin.getCodigo(), admin,
                ResultadoAuditoria.SUCESSO, admin.getCodigo(), "Entrada no ambiente de demonstracao",
                "{\"versao\":1,\"origem\":\"cenario-demo\"}");

        authenticateDemoAdmin();
        var d1 = emitir(1104L, "AZ075", 10, "Fatura para extrato");
        var parcial = emitir(1104L, "AZ5L", 4, "Documento parcialmente pago");
        pagar(parcial.id(), new BigDecimal("50.00"));
        var total = emitir(1101L, "CABAZ", 3, "Documento totalmente pago");
        pagar(total.id(), total.valorTotal());
        var anulado = emitir(1105L, "VTRES", 6, "Documento destinado a anulacao");
        emitir(1102L, "TRNAC", 2, "Documento para cliente de Evora");
        var multi = criar(1103L, "AZ075", 1, "Documento multipagina para validacao MD 15");
        for (int i = 0; i < 34; i++) linhaService.create(multi.id(), line(i % 2 == 0 ? "VTRES" : "VBREG", BigDecimal.ONE));
        documentoService.emitir(multi.id(), new DocumentoComercialEmitirDto("admin.demo"));
        Utilizador operador = utilizadorRepository.findById("operador.demo").orElseThrow();
        auditoriaService.registarComo(TipoAuditoriaEvento.TENTATIVA_ANULACAO_NEGADA,
                "DOCUMENTO_COMERCIAL", d1.id(), operador, ResultadoAuditoria.FALHA,
                d1.numeroDocumentoCompleto(), "Operacao recusada por permissao funcional",
                "{\"versao\":1,\"permissao\":\"DOCUMENTO_ANULAR\",\"demoSeedCancellationId\":" + anulado.id() + "}");
        entityManager.flush();
        // A prova de assinatura é verificada no commit da emissão; só depois se anula.
        return anulado.id();
    }

    private void authenticateDemoAdmin() {
        var authorities = PapelUtilizador.ADMINISTRADOR.permissoes().stream().map(p -> new SimpleGrantedAuthority(p.name())).toList();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin.demo", "N/A", authorities));
    }

    /** Retoma apenas a anulação identificada na auditoria imutável do próprio seed. */
    private Long pendingSeedCancellation() {
        return pendingSeedCancellation(new JdbcTemplate(dataSource));
    }

    static Long pendingSeedCancellation(JdbcTemplate jdbc) {
        var markers = jdbc.queryForList("""
            select dados_essenciais::jsonb ->> 'demoSeedCancellationId'
              from auditoria_evento
             where tipo_evento='TENTATIVA_ANULACAO_NEGADA' and utilizador_id='operador.demo'
               and dados_essenciais like '%"demoSeedCancellationId"%'
            """, String.class);
        if (markers.isEmpty()) return null; // Bases anteriores são apenas validadas, nunca modificadas.
        if (markers.size() != 1 || markers.get(0) == null || !markers.get(0).matches("[1-9][0-9]{0,18}"))
            throw new IllegalStateException("Retoma demo recusada: marcador de anulação ausente ou ambíguo");
        final long id;
        try { id = Long.parseLong(markers.get(0)); }
        catch (NumberFormatException e) { throw new IllegalStateException("Retoma demo recusada: identificador inválido", e); }
        var states = jdbc.queryForList("""
            select estado from documento_comercial
             where id=? and id_tipo_documento='FT' and serie='DEMO26' and numero_documento=4
               and numero_documento_completo='FT DEMO26/4' and id_cliente=1105
               and observacoes='Documento destinado a anulacao'
            """, String.class, id);
        if (states.size() != 1) throw new IllegalStateException("Retoma demo recusada: factura de destino não coincide com o marcador");
        if ("ANULADO".equals(states.get(0))) return null;
        if (!"EMITIDO".equals(states.get(0))) throw new IllegalStateException("Retoma demo recusada: estado da factura incompatível");
        Long count = jdbc.queryForObject("select count(*) from documento_comercial", Long.class);
        Long voided = jdbc.queryForObject("select count(*) from documento_comercial where estado='ANULADO'", Long.class);
        if (!Long.valueOf(6).equals(count) || !Long.valueOf(0).equals(voided))
            throw new IllegalStateException("Retoma demo recusada: cenário contém documentos adicionais ou anulações");
        return id;
    }

    private DocumentoComercialDto emitir(long cliente, String artigo, int quantidade, String obs) {
        var dto = criar(cliente, artigo, quantidade, obs);
        return documentoService.emitir(dto.id(), new DocumentoComercialEmitirDto("admin.demo"));
    }
    private DocumentoComercialDto criar(long cliente, String artigo, int quantidade, String obs) {
        var header = new DocumentoComercialCreateDto("FT","DEMO26",LocalDate.of(2026,6,23),cliente,null,"001","EUR","CON","TFB","P30","001",null,null,null,null,null,null,obs);
        return criacaoService.createComPrimeiraLinha(new DocumentoComercialComLinhaCreateDto(header, line(artigo, BigDecimal.valueOf(quantidade))));
    }
    private LinhaDocumentoComercialCreateDto line(String artigo, BigDecimal quantidade) {
        BigDecimal price = switch (artigo) { case "AZ075" -> new BigDecimal("12.50"); case "AZ5L" -> new BigDecimal("54.90"); case "VTRES" -> new BigDecimal("18.90"); case "VBREG" -> new BigDecimal("11.90"); case "CABAZ" -> new BigDecimal("39.90"); case "TRINT" -> new BigDecimal("35.00"); default -> new BigDecimal("10.00"); };
        return new LinhaDocumentoComercialCreateDto(TipoLinhaDocumento.COMERCIAL,artigo,null,quantidade,price,TipoDescontoLinha.PERCENTAGEM,BigDecimal.ZERO,null,null);
    }
    private void pagar(long documentoId, BigDecimal value) {
        var p = pendenteRepository.findByDocumentoComercialId(documentoId).orElseThrow();
        financeiroService.create(new DocumentoFinanceiroCreateDto("RC","DEMO26",LocalDate.of(2026,6,24),p.getCliente().getId(),"EUR","TFB",null,"admin.demo","Recebimento demonstrativo",List.of(new LinhaDocumentoFinanceiroCreateDto(p.getId(),value,BigDecimal.ZERO,BigDecimal.ZERO))));
    }
    private void saveUser(String code, String name, String email, String password, PapelUtilizador role) {
        Utilizador u = new Utilizador(code,name,email,passwordEncoder.encode(password),false); u.setPapel(role); utilizadorRepository.save(u);
    }
    private void requirePasswords() {
        if (adminPassword.length() < 8 || operadorPassword.length() < 8 || consultaPassword.length() < 8) throw new IllegalStateException("Defina as tres passwords demo por variaveis de ambiente (minimo 8 caracteres)");
    }
}
