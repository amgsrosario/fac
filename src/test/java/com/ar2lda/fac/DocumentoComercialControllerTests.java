package com.ar2lda.fac;

import com.ar2lda.fac.model.Artigo;
import com.ar2lda.fac.model.Armazem;
import com.ar2lda.fac.model.Cliente;
import com.ar2lda.fac.model.CodPostal;
import com.ar2lda.fac.model.Familia;
import com.ar2lda.fac.model.Moeda;
import com.ar2lda.fac.model.DocumentoComercial;
import com.ar2lda.fac.model.DocumentoFinanceiro;
import com.ar2lda.fac.model.Empresa;
import com.ar2lda.fac.model.MPagamento;
import com.ar2lda.fac.model.LinhaDocumentoFinanceiro;
import com.ar2lda.fac.model.Pendente;
import com.ar2lda.fac.model.Pais;
import com.ar2lda.fac.model.PPagamento;
import com.ar2lda.fac.model.RIva;
import com.ar2lda.fac.model.Serie;
import com.ar2lda.fac.model.TipoArtigo;
import com.ar2lda.fac.model.TipoTaxaIva;
import com.ar2lda.fac.model.TipoDocumento;
import com.ar2lda.fac.model.Transporte;
import com.ar2lda.fac.model.Utilizador;
import com.ar2lda.fac.repository.ArtigoRepository;
import com.ar2lda.fac.repository.ArmazemRepository;
import com.ar2lda.fac.repository.ClienteRepository;
import com.ar2lda.fac.repository.CodPostalRepository;
import com.ar2lda.fac.repository.DocumentoComercialRepository;
import com.ar2lda.fac.repository.DocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.EmpresaRepository;
import com.ar2lda.fac.repository.FamiliaRepository;
import com.ar2lda.fac.repository.LinhaDocumentoComercialRepository;
import com.ar2lda.fac.repository.LinhaDocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.MoedaRepository;
import com.ar2lda.fac.repository.MPagamentoRepository;
import com.ar2lda.fac.repository.PaisRepository;
import com.ar2lda.fac.repository.PendenteRepository;
import com.ar2lda.fac.repository.PPagamentoRepository;
import com.ar2lda.fac.repository.RIvaRepository;
import com.ar2lda.fac.repository.SerieRepository;
import com.ar2lda.fac.repository.TipoTaxaIvaRepository;
import com.ar2lda.fac.repository.TipoDocumentoRepository;
import com.ar2lda.fac.repository.TransporteRepository;
import com.ar2lda.fac.repository.UtilizadorRepository;
import com.ar2lda.fac.repository.AuditoriaEventoRepository;
import com.ar2lda.fac.model.TipoAuditoriaEvento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ArrayList;

import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@org.springframework.context.annotation.Import(com.ar2lda.fac.testinfra.FiscalSignatureTestConfiguration.class)
class DocumentoComercialControllerTests {
    @org.springframework.test.context.DynamicPropertySource
    static void isolatedControllerDatabase(org.springframework.test.context.DynamicPropertyRegistry registry) {
        String url = System.getenv("FAC_TEST_CONTROLLER_DATASOURCE_URL");
        if (url != null && !url.isBlank()) {
            registry.add("spring.datasource.url", () -> url);
        }
    }

    @Autowired private org.springframework.jdbc.core.JdbcTemplate financialIsolationDb;
    @Autowired private jakarta.persistence.EntityManager financialFixtureEntities;
    @Autowired private com.ar2lda.fac.financial.FinancialQueries financialQueries;
    private Long financialOperationsBefore;
    @BeforeEach void rememberLegacyReceiptIsolation() {
        financialOperationsBefore=financialIsolationDb.queryForObject("select count(*) from financial_operation where kind='SETTLE'", Long.class);
    }
    @AfterEach void legacyReceiptsDoNotSettleFinancialCore() {
        org.assertj.core.api.Assertions.assertThat(financialIsolationDb.queryForObject("select count(*) from financial_operation where kind='SETTLE'", Long.class))
                .as("Legacy receipts do not settle OP21 positions")
                .isEqualTo(financialOperationsBefore);
    }


    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-07-21T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentoComercialRepository documentoRepository;

    @Autowired
    private LinhaDocumentoComercialRepository linhaDocumentoComercialRepository;

    @Autowired
    private DocumentoFinanceiroRepository documentoFinanceiroRepository;

    @Autowired
    private LinhaDocumentoFinanceiroRepository linhaDocumentoFinanceiroRepository;

    @Autowired
    private EmpresaRepository empresaRepository;

    @Autowired
    private TipoDocumentoRepository tipoDocumentoRepository;

    @Autowired
    private SerieRepository serieRepository;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private ArmazemRepository armazemRepository;

    @Autowired
    private CodPostalRepository codPostalRepository;

    @Autowired
    private PaisRepository paisRepository;

    @Autowired
    private MoedaRepository moedaRepository;

    @Autowired
    private MPagamentoRepository mPagamentoRepository;

    @Autowired
    private RIvaRepository rIvaRepository;

    @Autowired
    private PPagamentoRepository pPagamentoRepository;

    @Autowired
    private TransporteRepository transporteRepository;

    @Autowired
    private FamiliaRepository familiaRepository;

    @Autowired
    private TipoTaxaIvaRepository tipoTaxaIvaRepository;

    @Autowired
    private ArtigoRepository artigoRepository;

    @Autowired
    private PendenteRepository pendenteRepository;

    @Autowired
    private UtilizadorRepository utilizadorRepository;

    @Autowired
    private AuditoriaEventoRepository auditoriaEventoRepository;

    private Cliente cliente;
    private Armazem armazem;
    private Artigo artigo;
    private PPagamento pPagamento;
    private MPagamento mPagamento;

    @BeforeEach
    void setup() {
        linhaDocumentoFinanceiroRepository.deleteAll();
        documentoFinanceiroRepository.deleteAll();
        pendenteRepository.deleteAll();
        linhaDocumentoComercialRepository.deleteAll();
        documentoRepository.deleteAll();

        CodPostal codPostal = codPostalRepository.findById("3750-004")
                .orElseGet(() -> codPostalRepository.save(new CodPostal("3750-004", "Águeda")));
        Pais pais = paisRepository.findById("PT").orElseThrow();
        Moeda moeda = moedaRepository.findById("EUR")
                .orElseGet(() -> moedaRepository.save(new Moeda("EUR", "Euro", BigDecimal.ONE, BigDecimal.ONE, "EUR", 2, "978")));
        RIva riva = rIvaRepository.findById("CON")
                .orElseGet(() -> rIvaRepository.save(new RIva("CON", "Continente")));
        TipoTaxaIva taxaNormal = tipoTaxaIvaRepository.findById("NORMAL").orElseThrow();
        pPagamento = pPagamentoRepository.findById("P30").orElseGet(() -> {
            PPagamento prazo = new PPagamento();
            prazo.setId("P30");
            prazo.setNome("30 dias");
            prazo.setDias(30);
            return pPagamentoRepository.save(prazo);
        });
        Transporte transporte = transporteRepository.save(new Transporte("DCT", "Transporte documento"));
        mPagamento = new MPagamento();
        mPagamento.setId("MDC");
        mPagamento.setNome("Transferencia");
        mPagamento = mPagamentoRepository.save(mPagamento);

        Empresa empresa = empresaRepository.findById(Empresa.EMPRESA_ID).orElseGet(Empresa::new);
        empresa.setNome("Empresa FAC");
        empresa.setNif("500000000");
        empresa.setMorada("Rua Empresa");
        empresa.setMorada1(null);
        empresa.setCodPostal(codPostal);
        empresa.setLocalidade("Agueda");
        empresa.setPais(pais);
        empresa.setCapitalSocial(BigDecimal.ZERO);
        empresa.setMatriculaRegistoComercial("CRC 1");
        empresa.setCae("62010");
        empresa.setDescricaoCae("Atividades informaticas");
        empresa.setEmail("empresa@fac.test");
        empresa.setWeb("https://fac.test");
        empresaRepository.save(empresa);

        TipoDocumento tipoDocumento = new TipoDocumento("DCT", "Documento teste", null, null, null, null, 1, 1, 1, false);
        tipoDocumento.setCodigoFiscal("FT");
        tipoDocumento = com.ar2lda.fac.testinfra.GovernedTypeFixtures.bind(financialIsolationDb, tipoDocumento);
        tipoDocumentoRepository.save(tipoDocumento);
        TipoDocumento tipoDocumentoFinanceiro = new TipoDocumento("RCB", "Recibo teste", null, null, null, null, 3, 1, 2, true);
        tipoDocumentoFinanceiro.setCodigoFiscal("RC");
        tipoDocumentoRepository.save(tipoDocumentoFinanceiro);
        serieRepository.save(new Serie(tipoDocumentoFinanceiro, "A", "Serie recibo", "RCB2026", java.time.LocalDate.of(2026, 1, 1)));
        serieRepository.save(new Serie(tipoDocumento, "A", "Série A", "DCT2026", java.time.LocalDate.of(2026, 1, 1)));

        cliente = new Cliente();
        cliente.setNome("Cliente Documento");
        cliente.setMorada("Rua Cliente");
        cliente.setLocalidade("Águeda");
        cliente.setCodPostal(codPostal);
        cliente.setPais(pais);
        cliente.setNif("509654321");
        cliente.setMoeda(moeda);
        cliente.setEmail("cliente.documento@fac.test");
        cliente.setRiva(riva);
        cliente.setMPagamento(mPagamento);
        cliente.setPPagamento(pPagamento);
        cliente.setTransporte(transporte);
        cliente = clienteRepository.save(cliente);

        armazem = new Armazem("T01", "Armazém Documento", "Rua Armazém", null, "Águeda");
        armazem.setCodPostal(codPostal);
        armazem.setPais(pais);
        armazem = armazemRepository.save(armazem);

        Familia familia = familiaRepository.save(new Familia("Teste"));
        artigo = new Artigo("ARTLINHA");
        artigo.setDescricao("Artigo Linha");
        artigo.setTipoArtigo(TipoArtigo.ARTIGO);
        artigo.setUnidade("UN");
        artigo.setFamilia(familia);
        artigo.setPeso(new BigDecimal("1.250"));
        artigo.setIvaCompra(taxaNormal);
        artigo.setIvaVenda(taxaNormal);
        artigo.setPvp(new BigDecimal("10.000000"));
        artigo = artigoRepository.save(artigo);

        utilizadorRepository.save(new Utilizador(
                "EMISSOR",
                "Utilizador Emissor",
                "emissor@fac.test",
                "$2a$10$123456789012345678901uZVXKMcIlbsK8PL5kN1l4I2zxIlW85ee",
                false
        ));
    }

    private String criarDocumentoComPrimeiraLinha() throws Exception {
        return mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");
    }

    private Cliente criarClienteTeste(String nome, String nif) {
        CodPostal codPostal = codPostalRepository.findById("3750-004").orElseThrow();
        Pais pais = paisRepository.findById("PT").orElseThrow();
        Moeda moeda = moedaRepository.findById("EUR").orElseThrow();
        RIva riva = rIvaRepository.findById("CON").orElseThrow();
        Transporte transporte = transporteRepository.findById("DCT").orElseThrow();

        Cliente novoCliente = new Cliente();
        novoCliente.setNome(nome);
        novoCliente.setMorada("Rua " + nome);
        novoCliente.setLocalidade("Agueda");
        novoCliente.setCodPostal(codPostal);
        novoCliente.setPais(pais);
        novoCliente.setNif(nif);
        novoCliente.setMoeda(moeda);
        novoCliente.setEmail(nif + "@fac.test");
        novoCliente.setRiva(riva);
        novoCliente.setMPagamento(mPagamento);
        novoCliente.setPPagamento(pPagamento);
        novoCliente.setTransporte(transporte);
        return clienteRepository.save(novoCliente);
    }

    private String criarDocumentoComPrimeiraLinha(Cliente clienteDocumento, String dataEmissao) throws Exception {
        return mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "%s",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(dataEmissao, clienteDocumento.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");
    }

    private Long documentoId(String documentoLocation) {
        return Long.valueOf(documentoLocation.substring(documentoLocation.lastIndexOf('/') + 1));
    }

    private void emitir(String documentoLocation) throws Exception {
        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emissorId\":\"EMISSOR\"}"))
                .andExpect(status().isOk());
    }

    private void liquidar(Pendente pendente, Cliente clienteDocumento, BigDecimal valorALiquidar) throws Exception {
        liquidar(pendente, clienteDocumento, valorALiquidar, "2026-07-20");
    }

    private void liquidar(Pendente pendente, Cliente clienteDocumento, BigDecimal valorALiquidar, String dataEmissao) throws Exception {
        mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoDocumentoId": "RCB",
                                  "serie": "A",
                                  "dataEmissao": "%s",
                                  "clienteId": %d,
                                  "moedaId": "EUR",
                                  "mPagamentoId": "%s",
                                  "emissorId": "EMISSOR",
                                  "linhas": [
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": %s,
                                      "descontoValor": 0
                                    }
                                  ]
                                }
                                """.formatted(
                                dataEmissao,
                                clienteDocumento.getId(),
                                mPagamento.getId(),
                                pendente.getId(),
                                valorALiquidar.toPlainString()
                        )))
                .andExpect(status().isCreated());
    }

    private Long adicionarLinhaComercial(String documentoLocation, String descricao) throws Exception {
        mockMvc.perform(post(documentoLocation + "/linhas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "artigoId": "ARTLINHA",
                                  "descricao": "%s",
                                  "quantidade": 1,
                                  "precoUnitario": 10
                                }
                                """.formatted(descricao)))
                .andExpect(status().isCreated());
        List<com.ar2lda.fac.model.LinhaDocumentoComercial> linhas =
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation));
        return linhas.get(linhas.size() - 1).getId();
    }

    private Long adicionarLinhaTexto(String documentoLocation, String descricao) throws Exception {
        mockMvc.perform(post(documentoLocation + "/linhas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoLinha": "TEXTO",
                                  "descricao": "%s"
                                }
                                """.formatted(descricao)))
                .andExpect(status().isCreated());
        List<com.ar2lda.fac.model.LinhaDocumentoComercial> linhas =
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation));
        return linhas.get(linhas.size() - 1).getId();
    }

    @Test
    void dashboardComercialSeparaFluxosDoPeriodoDaPosicaoAtual() throws Exception {
        String emitidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-06");
        String anuladoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-07");
        emitir(emitidoLocation);
        emitir(anuladoLocation);
        mockMvc.perform(post(anuladoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Excluido do dashboard\"}"))
                .andExpect(status().isOk());

        Pendente pendente = pendenteRepository.findByDocumentoComercialId(documentoId(emitidoLocation)).orElseThrow();
        liquidar(pendente, cliente, new BigDecimal("2.300000"), "2026-07-20");
        documentoFinanceiroRepository.flush();
        pendenteRepository.flush();

        mockMvc.perform(get("/dashboard/comercial")
                        .param("dataInicio", "2026-06-01")
                        .param("dataFim", "2026-07-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodo.dataInicio").value("2026-06-01"))
                .andExpect(jsonPath("$.periodo.dataFim").value("2026-07-31"))
                .andExpect(jsonPath("$.moedaId").value("EUR"))
                .andExpect(jsonPath("$.vendas").value(12.300000))
                .andExpect(jsonPath("$.recebimentos").value(2.300000))
                .andExpect(jsonPath("$.valorEmAberto").value(10.000000))
                .andExpect(jsonPath("$.documentosVencidos.quantidade").value(1))
                .andExpect(jsonPath("$.documentosVencidos.valor").value(10.000000))
                .andExpect(jsonPath("$.evolucao[0].periodo").value("2026-06"))
                .andExpect(jsonPath("$.evolucao[0].vendas").value(12.300000))
                .andExpect(jsonPath("$.evolucao[1].periodo").value("2026-07"))
                .andExpect(jsonPath("$.evolucao[1].recebimentos").value(2.300000))
                .andExpect(jsonPath("$.clientesComMaiorSaldo[0].clienteId").value(cliente.getId()))
                .andExpect(jsonPath("$.clientesComMaiorSaldo[0].saldo").value(10.000000));
    }

    @Test
    void dashboardComercialRejeitaPeriodoInvertido() throws Exception {
        mockMvc.perform(get("/dashboard/comercial")
                        .param("dataInicio", "2026-07-31")
                        .param("dataFim", "2026-07-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listagensAnaliticasExcluemRascunhosEMantemValoresOficiais() throws Exception {
        criarDocumentoComPrimeiraLinha();
        String emitidoLocation = criarDocumentoComPrimeiraLinha();

        mockMvc.perform(post(emitidoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emissorId\":\"EMISSOR\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.estado").value("EMITIDO"))
                .andExpect(jsonPath("$.content[0].documento.valorIvaTotal").value(2.3))
                .andExpect(jsonPath("$.content[0].documento.valorTotal").value(12.3))
                .andExpect(jsonPath("$.content[0].valorLiquido").value(10.0));
    }

    @Test
    void listagemDetalheComercialFiltraClienteEArtigoSemMostrarLinhasDeRascunho() throws Exception {
        criarDocumentoComPrimeiraLinha();
        String emitidoLocation = criarDocumentoComPrimeiraLinha();
        adicionarLinhaTexto(emitidoLocation, "Nota sem artigo");

        mockMvc.perform(post(emitidoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emissorId\":\"EMISSOR\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("clienteId", String.valueOf(cliente.getId()))
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("clienteId", String.valueOf(cliente.getId()))
                        .param("mostrarTexto", "true")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("clienteId", String.valueOf(cliente.getId()))
                        .param("artigoId", "ARTLINHA")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].linha.artigoId").value("ARTLINHA"));
    }

    @Test
    void listagensAnaliticasExcluemAnuladosPorDefeitoEPermitemIncluiLos() throws Exception {
        String rascunhoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-05");
        String emitidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-06");
        String anuladoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-07");

        mockMvc.perform(post(emitidoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emissorId\":\"EMISSOR\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(anuladoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emissorId\":\"EMISSOR\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(anuladoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Documento anulado para listagem\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.estado").value("EMITIDO"));

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("mostrarAnulados", "true")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].documento.estado",
                        org.hamcrest.Matchers.containsInAnyOrder("EMITIDO", "ANULADO")));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.estado").value("EMITIDO"));

        mockMvc.perform(get("/documentos-comerciais")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].estado",
                        org.hamcrest.Matchers.hasItem("RASCUNHO")))
                .andExpect(jsonPath("$.content[*].id",
                        org.hamcrest.Matchers.hasItem(documentoId(rascunhoLocation).intValue())));
    }

    @Autowired
    private com.ar2lda.fac.service.ListagensService listagensService;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Autowired
    private com.ar2lda.fac.service.ExtratoClienteService extratoClienteService;

    @Test
    void lookupsRemotosPreservamGramaticaPaginacaoEDefaults() throws Exception {
        for (int i = 0; i < 45; i++) {
            criarClienteTeste("Lookup " + String.format("%02d", i), "50988" + String.format("%04d", i));
            Artigo novo = new Artigo("LOOK" + String.format("%02d", i));
            novo.setDescricao("Lookup " + i);
            novo.setTipoArtigo(TipoArtigo.ARTIGO);
            novo.setUnidade("UN"); novo.setFamilia(artigo.getFamilia());
            novo.setIvaCompra(artigo.getIvaCompra()); novo.setIvaVenda(artigo.getIvaVenda());
            novo.setPvp(new BigDecimal("12.500000")); artigoRepository.save(novo);
        }
        Cliente alvo = criarClienteTeste("Último Águeda", "509999123");
        alvo.setTel("912345678");
        entityManager.flush(); entityManager.clear();
        mockMvc.perform(get("/clientes/lookup").param("search", "lookup"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.totalElements").value(45)).andExpect(jsonPath("$.totalPages").value(3));
        mockMvc.perform(get("/clientes/lookup").param("search", "lookup").param("page", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(5));
        for (String search : List.of("ultimo agueda", "nome:^ultimo nif:=509999123", "telemóvel:=912345678", "nif:$9123")) {
            mockMvc.perform(get("/clientes/lookup").param("search", search))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(alvo.getId()))
                    .andExpect(jsonPath("$.content[0].moedaId").value("EUR"));
        }
        mockMvc.perform(get("/clientes/lookup").param("search", "nome:!lookup"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/artigos/lookup").param("search", "familia:=" + artigo.getFamilia().getId() + " codigo:=LOOK44"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].codigo").value("LOOK44"))
                .andExpect(jsonPath("$.content[0].pvp").value(12.5))
                .andExpect(jsonPath("$.content[0].unidade").value("UN"))
                .andExpect(jsonPath("$.content[0].ivaVendaId").value("NORMAL"));
        mockMvc.perform(get("/artigos/lookup").param("search", "pvp:=12.5").param("filter.codigo", "$44"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/artigos/lookup").param("search", "iva:=NOR codigo:=LOOK44"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        // Unknown qualifiers and symbols remain literal text, as in EntityLookup; structural fields are rejected.
        for (String search : List.of("desconhecido:=12", ">LOOK44", "%' OR 1=1 --")) {
            mockMvc.perform(get("/artigos/lookup").param("search", search))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        }
        mockMvc.perform(get("/artigos/lookup").param("sort", "codigo;drop table artigo,asc")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/clientes/lookup").param("filter.password", "x")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/clientes/lookup").param("size", "500")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/clientes/lookup").param("context", "global").param("search", "=509999123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void lookupsRemotosOrdenamNumericamenteComoOComponente() throws Exception {
        criarClienteTeste("Ordenação A10", "509771010");
        criarClienteTeste("Ordenação A2", "509771002");
        entityManager.flush();
        mockMvc.perform(get("/clientes/lookup").param("search", "ordenacao").param("sort", "nome,asc").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].nome").value("Ordenação A2"))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get("/clientes/lookup").param("search", "ordenacao").param("sort", "nome,asc").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].nome").value("Ordenação A10"));
    }

    @Test
    void lookupsRemotosSemTaxasAtivasUsamIdComoRotulo() throws Exception {
        tipoTaxaIvaRepository.findAll().forEach(taxa -> taxa.setInativo(true));
        entityManager.flush();
        mockMvc.perform(get("/artigos/lookup").param("search", "iva:=NORMAL codigo:=ARTLINHA"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void extratosClientesProcessamBlocosSemEntidadesEComSemanticaEquivalente() throws Exception {
        var clientesVolume = new java.util.ArrayList<Cliente>();
        for (int i = 0; i < 105; i++) {
            String nome = List.of("Zulu", "alfa", "ALFA", "Águeda", "ábaco", "İris").get(i % 6);
            Cliente novo = criarClienteTeste(nome, String.valueOf(509100000 + i));
            novo.setInativo(i > 0 && i < 104 && i % 2 == 0);
            clientesVolume.add(novo);
        }
        Cliente primeiro = clientesVolume.getFirst();
        Cliente ultimo = clientesVolume.getLast();
        String anterior = criarDocumentoComPrimeiraLinha(primeiro, "2026-05-31");
        emitir(anterior);
        String inicial = criarDocumentoComPrimeiraLinha(primeiro, "2026-06-01");
        emitir(inicial);
        String anulado = criarDocumentoComPrimeiraLinha(ultimo, "2026-06-15");
        emitir(anulado);
        mockMvc.perform(post(anulado + "/anular").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Teste de extratos\"}"))
                .andExpect(status().isOk());
        String fim = criarDocumentoComPrimeiraLinha(ultimo, "2026-06-30");
        emitir(fim);
        String futuro = criarDocumentoComPrimeiraLinha(ultimo, "2026-07-01");
        emitir(futuro);
        liquidar(pendenteRepository.findByDocumentoComercialId(documentoId(anterior)).orElseThrow(),
                primeiro, new BigDecimal("2.3"), "2026-05-31");
        liquidar(pendenteRepository.findByDocumentoComercialId(documentoId(inicial)).orElseThrow(),
                primeiro, new BigDecimal("2.3"), "2026-06-30");
        LocalDate inicio = LocalDate.of(2026, 6, 1);
        LocalDate finalPeriodo = LocalDate.of(2026, 6, 30);
        entityManager.flush();
        var esperados = clienteRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(Cliente::getNome, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Cliente::getId))
                .map(Cliente::getId).toList();
        entityManager.clear();
        var stats = entityManager.getEntityManagerFactory().unwrap(org.hibernate.SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        java.util.List<com.ar2lda.fac.controller.dto.ExtratoClienteDto> todos;
        try {
            todos = extratoClienteService.getExtratos(null, inicio, finalPeriodo);
            org.assertj.core.api.Assertions.assertThat(stats.getPrepareStatementCount()).isEqualTo(10);
            org.assertj.core.api.Assertions.assertThat(stats.getEntityLoadCount()).isZero();
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
        org.assertj.core.api.Assertions.assertThat(todos).extracting(e -> e.clienteId())
                .containsExactlyElementsOf(esperados);
        for (Long id : List.of(primeiro.getId(), ultimo.getId(), clientesVolume.get(50).getId())) {
            var legado = extratoClienteService.getExtrato(id, inicio, finalPeriodo);
            var emBloco = todos.stream().filter(e -> e.clienteId().equals(id)).findFirst().orElseThrow();
            org.assertj.core.api.Assertions.assertThat(emBloco).usingRecursiveComparison()
                    .ignoringFields("geradoEm").isEqualTo(legado);
        }
        var ids = clientesVolume.reversed().stream().map(Cliente::getId).toList();
        var selecionados = extratoClienteService.getExtratos(ids, inicio, finalPeriodo);
        org.assertj.core.api.Assertions.assertThat(selecionados).extracting(e -> e.clienteId()).containsExactlyElementsOf(ids);
        org.assertj.core.api.Assertions.assertThat(extratoClienteService.getExtratos(List.of(primeiro.getId()), inicio, finalPeriodo))
                .hasSize(1);
        var saldoPrimeiro = todos.stream().filter(e -> e.clienteId().equals(primeiro.getId())).findFirst().orElseThrow()
                .moedas().getFirst();
        org.assertj.core.api.Assertions.assertThat(saldoPrimeiro.anterior().saldo()).isEqualByComparingTo("10");
        org.assertj.core.api.Assertions.assertThat(saldoPrimeiro.totalFinal().saldo()).isEqualByComparingTo("20");
        mockMvc.perform(get("/extratos/clientes").param("dataInicial", inicio.toString())
                        .param("dataFinal", finalPeriodo.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(esperados.size()));
    }

    @Test
    void listagemPendentesPaginaVolumeComTotaisGlobaisEPesquisaLiteral() throws Exception {
        Cliente volume = criarClienteTeste("Volume %_ Alpha", "509000081");
        Cliente outro = criarClienteTeste("Volume Beta", "509000082");
        var ids = new java.util.ArrayList<Long>();
        for (int i = 0; i < 65; i++) {
            String location = criarDocumentoComPrimeiraLinha(i < 60 ? volume : outro, "2026-06-01");
            emitir(location);
            ids.add(documentoId(location));
        }
        Pendente pagoAntes = pendenteRepository.findByDocumentoComercialId(ids.get(0)).orElseThrow();
        Pendente parcial = pendenteRepository.findByDocumentoComercialId(ids.get(1)).orElseThrow();
        Pendente pagoDepois = pendenteRepository.findByDocumentoComercialId(ids.get(2)).orElseThrow();
        liquidar(pagoAntes, volume, pagoAntes.getValorPendente(), "2026-07-01");
        liquidar(parcial, volume, new BigDecimal("5"), "2026-07-10");
        liquidar(pagoDepois, volume, pagoDepois.getValorPendente(), "2026-07-25");

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        for (boolean historico : List.of(false, true)) {
            String endpoint = historico ? "/listagens/pendentes-a-data" : "/listagens/pendentes";
            var legado = historico
                    ? listagensService.pendentesAData(LocalDate.of(2026, 7, 20), List.of(), false)
                    : listagensService.pendentes(List.of(), false);
            var statistics = entityManager.getEntityManagerFactory()
                    .unwrap(org.hibernate.SessionFactory.class).getStatistics();
            boolean statisticsEnabled = statistics.isStatisticsEnabled();
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            try {
                listagensService.pendentesPagina(historico ? LocalDate.of(2026, 7, 20) : null,
                        List.of(), false, "", 0, 50);
                org.assertj.core.api.Assertions.assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
                org.assertj.core.api.Assertions.assertThat(statistics.getEntityLoadCount()).isZero();
            } finally {
                statistics.setStatisticsEnabled(statisticsEnabled);
            }
            int count = historico ? 64 : 63;
            var encontrados = new java.util.ArrayList<Long>();
            for (int page = 0; page < 4; page++) {
                var request = get(endpoint).param("dataReferencia", "2026-07-20").param("page", String.valueOf(page));
                var response = mockMvc.perform(request)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.linhas.length()").value(Math.min(20, count - page * 20)))
                        .andExpect(jsonPath("$.totalElements").value(count))
                        .andExpect(jsonPath("$.totalPages").value(4))
                        .andExpect(jsonPath("$.totais.total").value(historico ? 787.2 : 774.9))
                        .andExpect(jsonPath("$.totais.recebido").value(5))
                        .andExpect(jsonPath("$.totais.pendente").value(historico ? 782.2 : 769.9))
                        .andReturn();
                var json = mapper.readTree(response.getResponse().getContentAsString());
                for (var linha : json.get("linhas")) encontrados.add(linha.get("documentoId").asLong());
                org.assertj.core.api.Assertions.assertThat(json.get("totais"))
                        .isEqualTo(mapper.readTree(mapper.writeValueAsString(legado.totais())));
            }
            org.assertj.core.api.Assertions.assertThat(encontrados)
                    .containsExactlyElementsOf(legado.linhas().stream().map(l -> l.documentoId()).toList())
                    .doesNotHaveDuplicates();
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("size", "50"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.linhas.length()").value(50))
                    .andExpect(jsonPath("$.totalPages").value(2));
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("page", "99"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.linhas.length()").value(0))
                    .andExpect(jsonPath("$.totalElements").value(count))
                    .andExpect(jsonPath("$.totais.total").value(historico ? 787.2 : 774.9));
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("pesquisa", "  %_ ALPHA  ")
                            .param("apenasVencidos", "true").param("clienteIds", volume.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(count - 5))
                    .andExpect(jsonPath("$.totais.total").value(historico ? 725.7 : 713.4))
                    .andExpect(jsonPath("$.totais.recebido").value(5));
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("pesquisa", "inexistente"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.linhas.length()").value(0))
                    .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                    .andExpect(jsonPath("$.totais.pendente").value(0));
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("page", "-1"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get(endpoint).param("dataReferencia", "2026-07-20").param("size", "500"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void listagemPendentesADataPreservaLimiteAnulacaoERecibosAnulados() throws Exception {
        LocalDate referencia = LocalDate.of(2026, 7, 20);
        var limite = referencia.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toOffsetDateTime();
        var momentos = java.util.Arrays.asList(limite.minusSeconds(1), limite, limite.plusSeconds(1), null);
        var esperados = new java.util.ArrayList<Long>();
        for (int i = 0; i < momentos.size(); i++) {
            String location = criarDocumentoComPrimeiraLinha(cliente, "2026-06-01");
            emitir(location);
            Long id = documentoId(location);
            entityManager.flush();
            String auditoria = momentos.get(i) == null ? "" :
                    "motivo_anulacao = 'Teste anulacao', anulado_por_utilizador_id = 'EMISSOR', anulado_por_nome = 'Emissor', ";
            entityManager.createNativeQuery("update documento_comercial set " + auditoria
                            + "estado = 'ANULADO', anulado = true, data_hora_anulacao = :momento where id = :id")
                    .setParameter("momento", momentos.get(i)).setParameter("id", id).executeUpdate();
            if (i >= 2) esperados.add(id);
        }
        String pagoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-01");
        emitir(pagoLocation);
        Pendente pago = pendenteRepository.findByDocumentoComercialId(documentoId(pagoLocation)).orElseThrow();
        liquidar(pago, cliente, pago.getValorPendente(), "2026-07-10");
        entityManager.flush();
        entityManager.createNativeQuery("update documento_financeiro set anulado = true").executeUpdate();
        entityManager.clear();
        esperados.add(documentoId(pagoLocation));

        var legado = listagensService.pendentesAData(referencia, List.of(), false);
        var pagina = listagensService.pendentesPagina(referencia, List.of(), false, "", 0, 20);
        org.assertj.core.api.Assertions.assertThat(pagina.linhas()).isEqualTo(legado.linhas());
        org.assertj.core.api.Assertions.assertThat(pagina.totais()).isEqualTo(legado.totais());
        org.assertj.core.api.Assertions.assertThat(pagina.linhas().stream().map(l -> l.documentoId()))
                .containsExactlyInAnyOrderElementsOf(esperados);
        org.assertj.core.api.Assertions.assertThat(pagina.totalElements()).isEqualTo(3);
        org.assertj.core.api.Assertions.assertThat(pagina.totais().pendente()).isEqualByComparingTo("36.9");
    }

    @Test
    void reciboSemIdentidadeDePedidoERecusadoNaApi() throws Exception {
        mockMvc.perform(post("/documentos-financeiros").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResolvedException())
                        .isInstanceOf(org.springframework.web.bind.MissingRequestHeaderException.class));
    }

    @Test
    void listagemPendentesIncluiApenasDocumentosPorReceberComFiltroMultiCliente() throws Exception {
        Cliente segundoCliente = criarClienteTeste("Cliente Pendentes Dois", "509000002");
        Cliente clienteSemPendentes = criarClienteTeste("Cliente Sem Pendentes", "509000003");

        String abertoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-01-10");
        String parcialLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-07-10");
        String liquidadoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-02-10");
        String rascunhoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-03-10");
        String anuladoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-04-10");
        String futuroLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2999-01-10");

        emitir(abertoLocation);
        emitir(liquidadoLocation);
        emitir(anuladoLocation);
        emitir(parcialLocation);
        emitir(futuroLocation);

        Pendente parcial = pendenteRepository.findByDocumentoComercialId(documentoId(parcialLocation)).orElseThrow();
        Pendente liquidado = pendenteRepository.findByDocumentoComercialId(documentoId(liquidadoLocation)).orElseThrow();
        liquidar(parcial, segundoCliente, new BigDecimal("5.000000"));
        liquidar(liquidado, cliente, liquidado.getValorPendente());

        mockMvc.perform(post(anuladoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Sem efeito para pendentes\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/listagens/pendentes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[0].documentoId").value(documentoId(abertoLocation)))
                .andExpect(jsonPath("$.linhas[1].documentoId").value(documentoId(parcialLocation)))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItems(
                                documentoId(liquidadoLocation).intValue(),
                                documentoId(rascunhoLocation).intValue(),
                                documentoId(anuladoLocation).intValue(),
                                documentoId(futuroLocation).intValue()
                        )
                )))
                .andExpect(jsonPath("$.totais.total").value(24.600000))
                .andExpect(jsonPath("$.totais.recebido").value(5.000000))
                .andExpect(jsonPath("$.totais.pendente").value(19.600000));

        mockMvc.perform(get("/listagens/pendentes").param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(1))
                .andExpect(jsonPath("$.linhas[0].clienteId").value(segundoCliente.getId()))
                .andExpect(jsonPath("$.totais.total").value(12.300000))
                .andExpect(jsonPath("$.totais.recebido").value(5.000000))
                .andExpect(jsonPath("$.totais.pendente").value(7.300000));

        mockMvc.perform(get("/listagens/pendentes")
                        .param("clienteIds", String.valueOf(cliente.getId()))
                        .param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2));

        mockMvc.perform(get("/listagens/pendentes").param("clienteIds", String.valueOf(clienteSemPendentes.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(0))
                .andExpect(jsonPath("$.totais.total").value(0))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(0));
    }

    @Test
    void listagemPendentesFiltraApenasVencidosETambemExporta() throws Exception {
        Cliente segundoCliente = criarClienteTeste("Cliente Pendentes Vencidos Dois", "509000022");

        String vencidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-01");
        String naoVencidoLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-07-10");

        emitir(vencidoLocation);
        emitir(naoVencidoLocation);

        mockMvc.perform(get("/listagens/pendentes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.containsInAnyOrder(
                        documentoId(vencidoLocation).intValue(),
                        documentoId(naoVencidoLocation).intValue()
                )))
                .andExpect(jsonPath("$.totais.total").value(24.600000))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(24.600000));

        mockMvc.perform(get("/listagens/pendentes")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(1))
                .andExpect(jsonPath("$.linhas[0].documentoId").value(documentoId(vencidoLocation)))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(
                        documentoId(naoVencidoLocation).intValue()
                ))))
                .andExpect(jsonPath("$.totais.total").value(12.300000))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(12.300000));

        mockMvc.perform(get("/listagens/pendentes")
                        .param("clienteIds", String.valueOf(segundoCliente.getId()))
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(0))
                .andExpect(jsonPath("$.totais.total").value(0))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(0));

        MvcResult xlsx = mockMvc.perform(get("/listagens/pendentes/exportar/xlsx")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn();
        assertPendentesXlsx(xlsx.getResponse().getContentAsByteArray(), 1, "Vencimento: Apenas vencidos.");

        mockMvc.perform(get("/listagens/pendentes/exportar/pdf")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));
    }

    @Test
    void listagemPendentesADataReconstruiSaldoHistoricoClientesETambemExporta() throws Exception {
        Cliente segundoCliente = criarClienteTeste("Cliente Pendentes Data Dois", "509000012");
        Cliente clienteSemResultados = criarClienteTeste("Cliente Sem Pendentes Data", "509000013");

        String vencidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-01");
        String parcialLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-06-05");
        String naoVencidoLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-07-10");
        String liquidadoDepoisLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-07-11");
        String liquidadoAntesLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-07-12");
        String emitidoDepoisLocation = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-07-22");
        String rascunhoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-07-23");

        emitir(vencidoLocation);
        emitir(parcialLocation);
        emitir(naoVencidoLocation);
        emitir(liquidadoDepoisLocation);
        emitir(liquidadoAntesLocation);
        emitir(emitidoDepoisLocation);

        Pendente parcial = pendenteRepository.findByDocumentoComercialId(documentoId(parcialLocation)).orElseThrow();
        Pendente liquidadoAntes = pendenteRepository.findByDocumentoComercialId(documentoId(liquidadoAntesLocation)).orElseThrow();
        Pendente liquidadoDepois = pendenteRepository.findByDocumentoComercialId(documentoId(liquidadoDepoisLocation)).orElseThrow();
        liquidar(parcial, segundoCliente, new BigDecimal("5.000000"), "2026-07-08");
        liquidar(liquidadoAntes, cliente, liquidadoAntes.getValorPendente(), "2026-07-15");
        liquidar(liquidadoDepois, cliente, liquidadoDepois.getValorPendente(), "2026-07-25");

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(4))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.containsInAnyOrder(
                        documentoId(vencidoLocation).intValue(),
                        documentoId(parcialLocation).intValue(),
                        documentoId(naoVencidoLocation).intValue(),
                        documentoId(liquidadoDepoisLocation).intValue()
                )))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItems(
                        documentoId(liquidadoAntesLocation).intValue(),
                        documentoId(emitidoDepoisLocation).intValue(),
                        documentoId(rascunhoLocation).intValue()
                ))))
                .andExpect(jsonPath("$.totais.total").value(49.200000))
                .andExpect(jsonPath("$.totais.recebido").value(5.000000))
                .andExpect(jsonPath("$.totais.pendente").value(44.200000));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-04"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.containsInAnyOrder(
                        documentoId(vencidoLocation).intValue(),
                        documentoId(parcialLocation).intValue()
                )))
                .andExpect(jsonPath("$.totais.total").value(24.600000))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(24.600000));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(4))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(
                        documentoId(liquidadoDepoisLocation).intValue()
                ))))
                .andExpect(jsonPath("$.totais.total").value(49.200000))
                .andExpect(jsonPath("$.totais.recebido").value(5.000000))
                .andExpect(jsonPath("$.totais.pendente").value(44.200000));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20")
                        .param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[0].clienteId").value(segundoCliente.getId()))
                .andExpect(jsonPath("$.totais.total").value(24.600000))
                .andExpect(jsonPath("$.totais.recebido").value(5.000000))
                .andExpect(jsonPath("$.totais.pendente").value(19.600000));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20")
                        .param("clienteIds", String.valueOf(cliente.getId()))
                        .param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(4));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20")
                        .param("clienteIds", String.valueOf(clienteSemResultados.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(0))
                .andExpect(jsonPath("$.totais.total").value(0))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(0));

        mockMvc.perform(get("/listagens/pendentes-a-data/exportar/pdf")
                        .param("dataReferencia", "2026-07-20")
                        .param("clienteIds", String.valueOf(cliente.getId())))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("pendentes-a-data-2026-07-20.pdf")))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));

        mockMvc.perform(get("/listagens/pendentes-a-data/exportar/xlsx")
                        .param("dataReferencia", "2026-07-20")
                        .param("clienteIds", String.valueOf(cliente.getId()))
                        .param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("pendentes-a-data-2026-07-20.xlsx")))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));

        mockMvc.perform(get("/listagens/pendentes/exportar/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("todos-pendentes-")))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));

        mockMvc.perform(get("/listagens/pendentes/exportar/xlsx")
                        .param("clienteIds", String.valueOf(segundoCliente.getId())))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("todos-pendentes-")))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));
    }

    @Test
    void listagemPendentesADataFiltraApenasVencidosETambemExporta() throws Exception {
        String vencidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-01");
        String vencidoNaReferenciaLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-06-20");
        String naoVencidoLocation = criarDocumentoComPrimeiraLinha(cliente, "2026-07-10");

        emitir(vencidoLocation);
        emitir(vencidoNaReferenciaLocation);
        emitir(naoVencidoLocation);

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(3))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.containsInAnyOrder(
                        documentoId(vencidoLocation).intValue(),
                        documentoId(vencidoNaReferenciaLocation).intValue(),
                        documentoId(naoVencidoLocation).intValue()
                )))
                .andExpect(jsonPath("$.totais.total").value(36.900000))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(36.900000));

        mockMvc.perform(get("/listagens/pendentes-a-data")
                        .param("dataReferencia", "2026-07-20")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.containsInAnyOrder(
                        documentoId(vencidoLocation).intValue(),
                        documentoId(vencidoNaReferenciaLocation).intValue()
                )))
                .andExpect(jsonPath("$.linhas[*].documentoId", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(
                        documentoId(naoVencidoLocation).intValue()
                ))))
                .andExpect(jsonPath("$.totais.total").value(24.600000))
                .andExpect(jsonPath("$.totais.recebido").value(0))
                .andExpect(jsonPath("$.totais.pendente").value(24.600000));

        MvcResult xlsx = mockMvc.perform(get("/listagens/pendentes-a-data/exportar/xlsx")
                        .param("dataReferencia", "2026-07-20")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn();
        assertPendentesXlsx(xlsx.getResponse().getContentAsByteArray(), 2, "Vencimento: Apenas vencidos.");

        mockMvc.perform(get("/listagens/pendentes-a-data/exportar/pdf")
                        .param("dataReferencia", "2026-07-20")
                        .param("apenasVencidos", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                        .isGreaterThan(100));
    }

    private void assertPendentesXlsx(byte[] content, int expectedRows, String expectedFiltro) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            var sheet = workbook.getSheetAt(0);
            org.assertj.core.api.Assertions.assertThat(sheet.getRow(2).getCell(1).getStringCellValue())
                    .contains(expectedFiltro);
            int dataRows = 0;
            for (int rowIndex = 7; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                var row = sheet.getRow(rowIndex);
                if (row == null) {
                    continue;
                }
                var documentCell = row.getCell(1);
                if (documentCell != null && "Totais".equals(documentCell.getStringCellValue())) {
                    break;
                }
                dataRows++;
            }
            org.assertj.core.api.Assertions.assertThat(dataRows).isEqualTo(expectedRows);
        }
    }

    @Test
    void listagensAnaliticasFiltramClienteEIntervaloDeDatas() throws Exception {
        Cliente outroCliente = criarClienteTeste("Cliente Alternativo", "509654322");
        String documentoClienteBase = criarDocumentoComPrimeiraLinha(cliente, "2026-06-06");
        String documentoOutroCliente = criarDocumentoComPrimeiraLinha(outroCliente, "2026-06-07");
        String documentoForaDoIntervalo = criarDocumentoComPrimeiraLinha(cliente, "2026-07-01");

        for (String location : List.of(documentoClienteBase, documentoOutroCliente, documentoForaDoIntervalo)) {
            mockMvc.perform(post(location + "/emitir")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"emissorId\":\"EMISSOR\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("clienteId", String.valueOf(cliente.getId()))
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.clienteId").value(cliente.getId()));

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-07-01")
                        .param("dataFinal", "2026-07-31")
                        .param("clienteId", String.valueOf(cliente.getId()))
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId(documentoForaDoIntervalo)));
    }

    @Test
    void listagensAnaliticasAceitamFiltrosMultiplosRetrocompativeis() throws Exception {
        Cliente segundoCliente = criarClienteTeste("Cliente Multiselect Dois", "509654333");
        Cliente terceiroCliente = criarClienteTeste("Cliente Multiselect Tres", "509654344");
        String documentoClienteBase = criarDocumentoComPrimeiraLinha(cliente, "2026-06-06");
        String documentoSegundoCliente = criarDocumentoComPrimeiraLinha(segundoCliente, "2026-06-07");
        String documentoTerceiroCliente = criarDocumentoComPrimeiraLinha(terceiroCliente, "2026-06-08");

        for (String location : List.of(documentoClienteBase, documentoSegundoCliente, documentoTerceiroCliente)) {
            emitir(location);
        }

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("clienteIds", String.valueOf(cliente.getId()))
                        .param("clienteIds", String.valueOf(segundoCliente.getId()))
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].documento.clienteId", org.hamcrest.Matchers.containsInAnyOrder(
                        cliente.getId().intValue(),
                        segundoCliente.getId().intValue()
                )));

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("clienteId", String.valueOf(terceiroCliente.getId()))
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.clienteId").value(terceiroCliente.getId()));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("clienteIds", String.valueOf(cliente.getId()))
                        .param("clienteIds", String.valueOf(segundoCliente.getId()))
                        .param("artigoIds", "ARTLINHA")
                        .param("artigoIds", "INEXISTENTE")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].linha.artigoId", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("ARTLINHA"))));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("clienteIds", "-1")
                        .param("artigoIds", "INEXISTENTE")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listagensComerciaisPaginamOrdenamERejeitamSortDesconhecido() throws Exception {
        String primeiro = criarDocumentoComPrimeiraLinha(cliente, "2026-06-06");
        String segundo = criarDocumentoComPrimeiraLinha(cliente, "2026-06-07");
        emitir(primeiro);
        emitir(segundo);

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("page", "0")
                        .param("size", "1")
                        .param("sort", "dataEmissao,desc")
                        .param("sort", "id,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId(segundo)));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("page", "1")
                        .param("size", "1")
                        .param("sort", "documentoComercial.dataEmissao,asc")
                        .param("sort", "documentoComercial.id,asc")
                        .param("sort", "numeroLinha,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId(segundo)));

        mockMvc.perform(get("/listagens/documentos-comerciais")
                        .param("dataInicial", "2026-06-01")
                        .param("dataFinal", "2026-06-30")
                        .param("sort", "campoInexistente,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void criaDocumentoComPrimeiraLinhaAtomicamente() throws Exception {
        mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "INEXISTENTE",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isNotFound());

        String location = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.valorBruto").value(10.000000))
                .andExpect(jsonPath("$.valorIvaTotal").value(2.300000))
                .andExpect(jsonPath("$.valorTotal").value(12.300000))
                .andReturn()
                .getResponse()
                .getHeader("Location");

        Long documentoId = Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
        org.assertj.core.api.Assertions.assertThat(
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(documentoId)
        ).hasSize(1);
    }

    @Test
    void criaAtualizaEApagaRascunhoDocumentoComercial() throws Exception {
        String location = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30",
                                    "matricula": "AA-00-AA",
                                    "peso": 12.345,
                                    "observacoes": "Rascunho inicial"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("RASCUNHO"))
                .andExpect(jsonPath("$.numeroDocumento").doesNotExist())
                .andExpect(jsonPath("$.dataVencimento").value("2026-07-06"))
                .andExpect(jsonPath("$.clienteNome").value("Cliente Documento"))
                .andExpect(jsonPath("$.clientePais").value("PT"))
                .andExpect(jsonPath("$.cargaNome").value("Armazém Documento"))
                .andExpect(jsonPath("$.dataCarga").value("2026-06-06"))
                .andExpect(jsonPath("$.anulado").value(false))
                .andExpect(jsonPath("$.impresso").value(false))
                .andExpect(jsonPath("$.liquidado").value(false))
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matricula").value("AA-00-AA"));

        mockMvc.perform(put(location)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "dataEmissao": "2026-06-07",
                                  "armazemCargaId": "%s",
                                  "pPagamentoId": "P30",
                                  "matricula": "BB-00-BB",
                                  "observacoes": "Rascunho atualizado"
                                }
                                """.formatted(armazem.getId())))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataEmissao").value("2026-06-07"))
                .andExpect(jsonPath("$.dataVencimento").value("2026-07-07"))
                .andExpect(jsonPath("$.dataCarga").value("2026-06-07"))
                .andExpect(jsonPath("$.matricula").value("BB-00-BB"));

        mockMvc.perform(delete(location))
                .andExpect(status().isNoContent());

        Long deletedId = documentoId(location);
        org.assertj.core.api.Assertions.assertThat(documentoRepository.findById(deletedId)).isEmpty();
        org.assertj.core.api.Assertions.assertThat(
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(deletedId)
        ).isEmpty();
    }

    @Test
    void naoEliminaDocumentoEmitidoOuAnulado() throws Exception {
        String emitidoLocation = criarDocumentoComPrimeiraLinha();

        mockMvc.perform(post(emitidoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(delete(emitidoLocation))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Documento comercial já foi emitido ou está num estado incompatível"));

        String anuladoLocation = criarDocumentoComPrimeiraLinha();

        mockMvc.perform(post(anuladoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post(anuladoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Documento anulado para teste\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete(anuladoLocation))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Documento comercial já foi emitido ou está num estado incompatível"));
    }

    @Test
    void criaLinhaERecalculaTotaisDoCabecalho() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10,
                                    "tipoDesconto": "PERCENTAGEM",
                                    "desconto": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].numeroLinha").value(1))
                .andExpect(jsonPath("$[0].descricao").value("Artigo Linha"))
                .andExpect(jsonPath("$[0].valorBruto").value(20.000000))
                .andExpect(jsonPath("$[0].valorDesconto").value(2.000000))
                .andExpect(jsonPath("$[0].valorLinha").value(18.000000))
                .andExpect(jsonPath("$[0].tipoTaxaIvaId").value("NORMAL"))
                .andExpect(jsonPath("$[0].percentagemIva").value(23.00))
                .andExpect(jsonPath("$[0].peso").value(2.500));

        mockMvc.perform(get(documentoLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorBruto").value(20.000000))
                .andExpect(jsonPath("$.valorDesconto").value(2.000000))
                .andExpect(jsonPath("$.valorSujeitoNormal").value(18.000000))
                .andExpect(jsonPath("$.valorIvaNormal").value(4.140000))
                .andExpect(jsonPath("$.valorIvaTotal").value(4.140000))
                .andExpect(jsonPath("$.valorTotal").value(22.140000))
                .andExpect(jsonPath("$.peso").value(2.500));
    }

    @Test
    void criaLinhaTextoSemAlterarTotaisComerciais() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/linhas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoLinha": "TEXTO",
                                  "descricao": "Nota documental\\nsem impacto comercial"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroLinha").value(2))
                .andExpect(jsonPath("$.tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$.descricao").value("Nota documental\nsem impacto comercial"))
                .andExpect(jsonPath("$.artigoId").value(nullValue()))
                .andExpect(jsonPath("$.quantidade").value(nullValue()))
                .andExpect(jsonPath("$.valorLinha").value(nullValue()))
                .andExpect(jsonPath("$.tipoTaxaIvaId").value(nullValue()));

        mockMvc.perform(get(documentoLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorBruto").value(20.000000))
                .andExpect(jsonPath("$.valorDesconto").value(0.000000))
                .andExpect(jsonPath("$.valorSujeitoNormal").value(20.000000))
                .andExpect(jsonPath("$.valorIvaNormal").value(4.600000))
                .andExpect(jsonPath("$.valorIvaTotal").value(4.600000))
                .andExpect(jsonPath("$.valorTotal").value(24.600000))
                .andExpect(jsonPath("$.peso").value(2.500));

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tipoLinha").value("COMERCIAL"))
                .andExpect(jsonPath("$[1].tipoLinha").value("TEXTO"));
    }

    @Test
    void criaLinhasTextoVaziasSemAlterarTotaisComerciais() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();

        mockMvc.perform(post(documentoLocation + "/linhas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoLinha": "TEXTO",
                                  "descricao": ""
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroLinha").value(2))
                .andExpect(jsonPath("$.tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$.descricao").value(""))
                .andExpect(jsonPath("$.artigoId").value(nullValue()))
                .andExpect(jsonPath("$.quantidade").value(nullValue()))
                .andExpect(jsonPath("$.valorLinha").value(nullValue()))
                .andExpect(jsonPath("$.tipoTaxaIvaId").value(nullValue()));

        mockMvc.perform(post(documentoLocation + "/linhas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoLinha": "TEXTO"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numeroLinha").value(3))
                .andExpect(jsonPath("$.tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$.descricao").value(""))
                .andExpect(jsonPath("$.artigoId").value(nullValue()))
                .andExpect(jsonPath("$.quantidade").value(nullValue()))
                .andExpect(jsonPath("$.valorLinha").value(nullValue()))
                .andExpect(jsonPath("$.tipoTaxaIvaId").value(nullValue()));

        mockMvc.perform(get(documentoLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorBruto").value(10.000000))
                .andExpect(jsonPath("$.valorDesconto").value(0.000000))
                .andExpect(jsonPath("$.valorSujeitoNormal").value(10.000000))
                .andExpect(jsonPath("$.valorIvaNormal").value(2.300000))
                .andExpect(jsonPath("$.valorIvaTotal").value(2.300000))
                .andExpect(jsonPath("$.valorTotal").value(12.300000))
                .andExpect(jsonPath("$.peso").value(1.250));

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tipoLinha").value("COMERCIAL"))
                .andExpect(jsonPath("$[1].tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$[1].descricao").value(""))
                .andExpect(jsonPath("$[2].tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$[2].descricao").value(""));
    }

    @Test
    void converteLinhaComercialEmTextoVazioSemEmitirDocumentoSemLinhaComercial() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long primeira = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();

        mockMvc.perform(put(documentoLocation + "/linhas/" + primeira)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoLinha": "TEXTO",
                                  "descricao": ""
                                }
                                """))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(documentoLocation + "/linhas/" + primeira))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$.descricao").value(""))
                .andExpect(jsonPath("$.artigoId").value(nullValue()))
                .andExpect(jsonPath("$.quantidade").value(nullValue()))
                .andExpect(jsonPath("$.precoUnitario").value(nullValue()))
                .andExpect(jsonPath("$.valorLinha").value(nullValue()))
                .andExpect(jsonPath("$.tipoTaxaIvaId").value(nullValue()))
                .andExpect(jsonPath("$.percentagemIva").value(nullValue()))
                .andExpect(jsonPath("$.peso").value(nullValue()));

        mockMvc.perform(get(documentoLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorBruto").value(0.000000))
                .andExpect(jsonPath("$.valorDesconto").value(0.000000))
                .andExpect(jsonPath("$.valorIvaTotal").value(0.000000))
                .andExpect(jsonPath("$.valorTotal").value(0.000000))
                .andExpect(jsonPath("$.peso").value(nullValue()));

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reordenaTresLinhasComerciaisSemViolarUnicidade() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long primeira = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();
        Long segunda = adicionarLinhaComercial(documentoLocation, "Segunda");
        Long terceira = adicionarLinhaComercial(documentoLocation, "Terceira");

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d, %d]
                                }
                                """.formatted(terceira, segunda, primeira)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(terceira))
                .andExpect(jsonPath("$[0].numeroLinha").value(1))
                .andExpect(jsonPath("$[1].id").value(segunda))
                .andExpect(jsonPath("$[1].numeroLinha").value(2))
                .andExpect(jsonPath("$[2].id").value(primeira))
                .andExpect(jsonPath("$[2].numeroLinha").value(3));

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(terceira))
                .andExpect(jsonPath("$[0].numeroLinha").value(1))
                .andExpect(jsonPath("$[1].id").value(segunda))
                .andExpect(jsonPath("$[1].numeroLinha").value(2))
                .andExpect(jsonPath("$[2].id").value(primeira))
                .andExpect(jsonPath("$[2].numeroLinha").value(3));
    }

    @Test
    void reordenaMisturaDeTextoEComercialPreservandoDadosETotais() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long comercial1 = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();
        Long texto1 = adicionarLinhaTexto(documentoLocation, "Texto inicial");
        Long texto2 = adicionarLinhaTexto(documentoLocation, "Texto intermédio");
        Long comercial2 = adicionarLinhaComercial(documentoLocation, "Comercial final");

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d, %d, %d]
                                }
                                """.formatted(texto2, comercial2, texto1, comercial1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(texto2))
                .andExpect(jsonPath("$[0].tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$[0].descricao").value("Texto intermédio"))
                .andExpect(jsonPath("$[1].id").value(comercial2))
                .andExpect(jsonPath("$[1].tipoLinha").value("COMERCIAL"))
                .andExpect(jsonPath("$[2].id").value(texto1))
                .andExpect(jsonPath("$[2].tipoLinha").value("TEXTO"))
                .andExpect(jsonPath("$[3].id").value(comercial1))
                .andExpect(jsonPath("$[3].tipoLinha").value("COMERCIAL"));

        mockMvc.perform(get(documentoLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valorBruto").value(20.000000))
                .andExpect(jsonPath("$.valorIvaTotal").value(4.600000))
                .andExpect(jsonPath("$.valorTotal").value(24.600000));
    }

    @Test
    void rejeitaReordenacaoComConjuntoInvalidoSemAlterarOrdem() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long primeira = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();
        Long segunda = adicionarLinhaComercial(documentoLocation, "Segunda");
        Long terceira = adicionarLinhaComercial(documentoLocation, "Terceira");
        String outroDocumento = criarDocumentoComPrimeiraLinha();
        Long linhaOutroDocumento = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(outroDocumento)).get(0).getId();

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d, %d]
                                }
                                """.formatted(primeira, primeira, terceira)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d]
                                }
                                """.formatted(primeira, segunda)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d, 999999]
                                }
                                """.formatted(primeira, segunda)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d, %d]
                                }
                                """.formatted(primeira, segunda, linhaOutroDocumento)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": []
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(primeira))
                .andExpect(jsonPath("$[0].numeroLinha").value(1))
                .andExpect(jsonPath("$[1].id").value(segunda))
                .andExpect(jsonPath("$[1].numeroLinha").value(2))
                .andExpect(jsonPath("$[2].id").value(terceira))
                .andExpect(jsonPath("$[2].numeroLinha").value(3));
    }

    @Test
    void reordenacaoSoEPermitidaEmRascunho() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long primeira = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();
        Long segunda = adicionarLinhaComercial(documentoLocation, "Segunda");

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d]
                                }
                                """.formatted(segunda, primeira)))
                .andExpect(status().isOk());

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d]
                                }
                                """.formatted(primeira, segunda)))
                .andExpect(status().isConflict());

        mockMvc.perform(delete(documentoLocation + "/linhas/" + primeira))
                .andExpect(status().isConflict());

        mockMvc.perform(post(documentoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "motivo": "Teste de estado"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put(documentoLocation + "/linhas/ordem")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "linhaIds": [%d, %d]
                                }
                                """.formatted(primeira, segunda)))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteCompactaNumeroLinhaPreservandoOrdemRelativaIncluindoTexto() throws Exception {
        String documentoLocation = criarDocumentoComPrimeiraLinha();
        Long primeira = linhaDocumentoComercialRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documentoId(documentoLocation)).get(0).getId();
        Long texto = adicionarLinhaTexto(documentoLocation, "Texto a remover");
        Long terceira = adicionarLinhaComercial(documentoLocation, "Terceira");
        Long quarta = adicionarLinhaTexto(documentoLocation, "Texto final");

        mockMvc.perform(delete(documentoLocation + "/linhas/" + texto))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(documentoLocation + "/linhas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(primeira))
                .andExpect(jsonPath("$[0].numeroLinha").value(1))
                .andExpect(jsonPath("$[1].id").value(terceira))
                .andExpect(jsonPath("$[1].numeroLinha").value(2))
                .andExpect(jsonPath("$[2].id").value(quarta))
                .andExpect(jsonPath("$[2].numeroLinha").value(3));
    }

    @Test
    void documentoEmitidoGeraPendenteConsultavel() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EMITIDO"))
                .andExpect(jsonPath("$.numeroDocumento").value(1))
                .andExpect(jsonPath("$.atcud").value("DCT2026-1"))
                .andExpect(jsonPath("$.emissorId").value("EMISSOR"));

        DocumentoComercial documento = documentoRepository.findAll().get(0);
        org.assertj.core.api.Assertions.assertThat(documento.getCodigoValidacaoAt()).isEqualTo("DCT2026");
        org.assertj.core.api.Assertions.assertThat(documento.getAtcud()).isEqualTo("DCT2026-1");
        Pendente pendente = pendenteRepository.findByDocumentoComercialId(documento.getId()).orElseThrow();

        mockMvc.perform(get("/pendentes/" + pendente.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentoComercialId").value(documento.getId()))
                .andExpect(jsonPath("$.clienteId").value(cliente.getId()))
                .andExpect(jsonPath("$.tipoDocumentoId").value("DCT"))
                .andExpect(jsonPath("$.numeroDocumento").value(1))
                .andExpect(jsonPath("$.serieDocumento").value("A"))
                .andExpect(jsonPath("$.valorDocumento").value(24.600000))
                .andExpect(jsonPath("$.valorPendente").value(24.600000))
                .andExpect(jsonPath("$.dataDocumento").value("2026-06-06"))
                .andExpect(jsonPath("$.dataVencimento").value("2026-07-06"))
                .andExpect(jsonPath("$.moedaId").value("EUR"));
    }

    @Test
    void listaClientesComPendentesAbertosComPesquisaPaginacaoEContagem() throws Exception {
        Cliente segundo = criarClienteTeste("Cliente Alfa Lookup", "509654322");
        segundo.setEmail("lookup.cliente@fac.test");
        segundo.setLocalidade("Lisboa Lookup");
        segundo = clienteRepository.save(segundo);
        Cliente semPendentes = criarClienteTeste("Cliente Sem Saldo", "509654323");
        Cliente inativo = criarClienteTeste("Cliente Inativo Lookup", "509654324");
        inativo.setInativo(true);
        clienteRepository.save(inativo);

        emitir(criarDocumentoComPrimeiraLinha(segundo, "2026-04-01"));
        emitir(criarDocumentoComPrimeiraLinha(segundo, "2026-04-02"));
        emitir(criarDocumentoComPrimeiraLinha(cliente, "2026-04-03"));
        emitir(criarDocumentoComPrimeiraLinha(inativo, "2026-04-04"));

        for (String search : List.of(
                segundo.getId().toString(),
                "alfa lookup",
                segundo.getNif(),
                "lookup.cliente@fac.test",
                "lisboa lookup")) {
            mockMvc.perform(get("/clientes/com-pendentes")
                            .param("search", search)
                            .param("page", "0")
                            .param("size", "20"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(segundo.getId()))
                    .andExpect(jsonPath("$.content[0].codigo").value(segundo.getId()))
                    .andExpect(jsonPath("$.content[0].nome").value("Cliente Alfa Lookup"))
                    .andExpect(jsonPath("$.content[0].nif").value("509654322"))
                    .andExpect(jsonPath("$.content[0].moedaId").value("EUR"))
                    .andExpect(jsonPath("$.content[0].mPagamentoId").value(mPagamento.getId()))
                    .andExpect(jsonPath("$.content[0].quantidadePendentes").value(2));
        }

        mockMvc.perform(get("/clientes/com-pendentes")
                        .param("page", "0")
                        .param("size", "1")
                        .param("sort", "nome,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/clientes/com-pendentes")
                        .param("page", "1")
                        .param("size", "1")
                        .param("sort", "nome,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.number").value(1));

        mockMvc.perform(get("/clientes/com-pendentes").param("search", semPendentes.getNif()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/clientes/com-pendentes").param("search", inativo.getNif()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void listaTodosOsPendentesAbertosDoClienteComFiltroEOrdemDeterministica() throws Exception {
        Cliente outroCliente = criarClienteTeste("Outro Cliente Lookup", "509654325");
        String maisRecente = criarDocumentoComPrimeiraLinha(cliente, "2026-04-03");
        String maisAntigo = criarDocumentoComPrimeiraLinha(cliente, "2026-04-01");
        String parcial = criarDocumentoComPrimeiraLinha(cliente, "2026-04-02");
        String liquidado = criarDocumentoComPrimeiraLinha(cliente, "2026-04-04");
        String outro = criarDocumentoComPrimeiraLinha(outroCliente, "2026-04-05");
        for (String location : List.of(maisAntigo, parcial, maisRecente, liquidado, outro)) {
            emitir(location);
        }

        Pendente pendenteParcial = pendenteRepository.findByDocumentoComercialId(documentoId(parcial)).orElseThrow();
        liquidar(pendenteParcial, cliente, new BigDecimal("5.000000"));
        Pendente pendenteLiquidado = pendenteRepository.findByDocumentoComercialId(documentoId(liquidado)).orElseThrow();
        liquidar(pendenteLiquidado, cliente, pendenteLiquidado.getValorPendente());

        mockMvc.perform(get("/pendentes/clientes/" + cliente.getId() + "/abertos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].documentoComercialId").value(documentoId(maisAntigo)))
                .andExpect(jsonPath("$[1].documentoComercialId").value(documentoId(parcial)))
                .andExpect(jsonPath("$[1].valorPendente").value(7.300000))
                .andExpect(jsonPath("$[2].documentoComercialId").value(documentoId(maisRecente)));

        mockMvc.perform(get("/pendentes/clientes/" + cliente.getId() + "/abertos")
                        .param("moedaId", " eur "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/pendentes/clientes/" + cliente.getId() + "/abertos")
                        .param("moedaId", "USD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/pendentes/clientes/" + outroCliente.getId() + "/abertos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].clienteId").value(outroCliente.getId()));

        Cliente semPendentes = criarClienteTeste("Sem Pendentes Lookup", "509654326");
        mockMvc.perform(get("/pendentes/clientes/" + semPendentes.getId() + "/abertos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void suportaVolumeNoLookupECarregamentoCompletoDePendentes() throws Exception {
        Cliente clienteVolume = null;
        for (int index = 1; index <= 25; index++) {
            Cliente candidato = criarClienteTeste(
                    "Volume Lookup " + String.format("%02d", index),
                    String.format("58%07d", index)
            );
            emitir(criarDocumentoComPrimeiraLinha(candidato, "2026-04-01"));
            if (index == 1) {
                clienteVolume = candidato;
            }
        }
        for (int index = 2; index <= 100; index++) {
            emitir(criarDocumentoComPrimeiraLinha(clienteVolume, "2026-04-01"));
        }

        mockMvc.perform(get("/clientes/com-pendentes")
                        .param("search", "volume lookup")
                        .param("page", "0")
                        .param("size", "20")
                        .param("sort", "nome,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.totalElements").value(25))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/clientes/com-pendentes")
                        .param("search", "volume lookup")
                        .param("page", "1")
                        .param("size", "20")
                        .param("sort", "nome,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(5)));

        mockMvc.perform(get("/pendentes/clientes/" + clienteVolume.getId() + "/abertos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(100)));

        mockMvc.perform(get("/pendentes/conta-corrente")
                        .param("clienteId", clienteVolume.getId().toString())
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.totalElements").value(100))
                .andExpect(jsonPath("$.totalPages").value(5))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totais[0].moedaId").value("EUR"))
                .andExpect(jsonPath("$.totais[0].quantidade").value(100))
                .andExpect(jsonPath("$.totais[0].quantidadeAbertos").value(100));

        mockMvc.perform(get("/pendentes/conta-corrente")
                        .param("clienteId", clienteVolume.getId().toString())
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.totalElements").value(100));

        mockMvc.perform(get("/pendentes/conta-corrente")
                        .param("clienteId", clienteVolume.getId().toString())
                        .param("page", "1")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(50)))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/pendentes/conta-corrente")
                        .param("clienteId", clienteVolume.getId().toString())
                        .param("search", "sem-correspondencia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totais", hasSize(0)));
    }

    @Test
    void rejeitaEmissaoSemCodigoAtSemConsumirNumeracao() throws Exception {
        TipoDocumento tipoDocumento = tipoDocumentoRepository.findById("DCT").orElseThrow();
        serieRepository.save(new Serie(tipoDocumento, "SEMAT", "Série sem código AT", null, null));

        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "SEMAT",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 1,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "A série selecionada não possui código de validação atribuído pela AT."
                ));

        Serie serie = serieRepository.findById(new com.ar2lda.fac.model.SerieId("DCT", "SEMAT")).orElseThrow();
        DocumentoComercial documento = documentoRepository.findAll().get(0);
        org.assertj.core.api.Assertions.assertThat(serie.getNumerador()).isZero();
        org.assertj.core.api.Assertions.assertThat(documento.getEstado()).isEqualTo(com.ar2lda.fac.model.EstadoDocumentoComercial.RASCUNHO);
        org.assertj.core.api.Assertions.assertThat(documento.getNumeroDocumento()).isNull();
        org.assertj.core.api.Assertions.assertThat(documento.getAtcud()).isNull();
    }

    @Test
    void consultaImpressaoDocumentoComercialSemMarcarComoImpresso() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get(documentoLocation + "/impressao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empresa.nome").value("Empresa FAC"))
                .andExpect(jsonPath("$.empresa.nif").value("500000000"))
                .andExpect(jsonPath("$.documento.tipoDocumentoId").value("DCT"))
                .andExpect(jsonPath("$.documento.serie").value("A"))
                .andExpect(jsonPath("$.documento.numeroDocumento").value(1))
                .andExpect(jsonPath("$.documento.atcud").value("DCT2026-1"))
                .andExpect(jsonPath("$.documento.clienteNome").value("Cliente Documento"))
                .andExpect(jsonPath("$.documento.valorTotal").value(24.600000))
                .andExpect(jsonPath("$.documento.impresso").value(false))
                .andExpect(jsonPath("$.linhas[0].numeroLinha").value(1))
                .andExpect(jsonPath("$.linhas[0].artigoId").value("ARTLINHA"))
                .andExpect(jsonPath("$.linhas[0].valorLinha").value(20.000000));

        mockMvc.perform(get(documentoLocation + "/diagnostico/html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Relatorio de conferencia do documento comercial")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Nao e documento fiscal")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("DCT A/1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Artigo Linha")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("24.600000")));

        DocumentoComercial documento = documentoRepository.findAll().get(0);
        org.assertj.core.api.Assertions.assertThat(documento.isImpresso()).isFalse();
    }

    @Test
    void documentoEmitidoPodeSerAnuladoSeNaoTiverLiquidacao() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anulado").value(false));

        DocumentoComercial documento = documentoRepository.findAll().get(0);
        org.assertj.core.api.Assertions.assertThat(pendenteRepository.findByDocumentoComercialId(documento.getId())).isPresent();

        mockMvc.perform(post(documentoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Erro confirmado no documento\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANULADO"))
                .andExpect(jsonPath("$.anulado").value(true))
                .andExpect(jsonPath("$.motivoAnulacao").value("Erro confirmado no documento"))
                .andExpect(jsonPath("$.liquidado").value(false));

        Pendente pendenteAnulado = pendenteRepository.findByDocumentoComercialId(documento.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(pendenteAnulado.getValorPendente()).isEqualByComparingTo("0.000000");
        org.assertj.core.api.Assertions.assertThat(auditoriaEventoRepository.findAll())
                .anyMatch(evento -> evento.getTipoEvento() == TipoAuditoriaEvento.DOCUMENTO_ANULADO
                        && documento.getId().toString().equals(evento.getEntidadeId())
                        && "EMISSOR".equals(evento.getUtilizadorId())
                        && evento.getDadosEssenciais().contains("Erro confirmado no documento"));

        mockMvc.perform(post(documentoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Segunda tentativa de anulacao\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void documentoFinanceiroLiquidaParcialmentePendente() throws Exception {
        LocalDate dataEmissao = LocalDate.now().minusDays(15);
        LocalDate dataVencimento = dataEmissao.plusDays(pPagamento.getDias());
        int anoDocumentoFinanceiro = dataEmissao.getYear();
        String atcudDocumentoFinanceiro = "RCB" + anoDocumentoFinanceiro + "-1";

        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "%s",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(dataEmissao, cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EMITIDO"))
                .andExpect(jsonPath("$.numeroDocumento").value(1));

        DocumentoComercial documento = documentoRepository.findAll().get(0);
        Pendente pendente = pendenteRepository.findByDocumentoComercialId(documento.getId()).orElseThrow();

        String financeiroLocation = mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoDocumentoId": "RCB",
                                  "serie": "A",
                                  "dataEmissao": "%s",
                                  "clienteId": %d,
                                  "moedaId": "EUR",
                                  "mPagamentoId": "%s",
                                  "dataHoraOperacao": "%sT12:00:00+01:00",
                                  "emissorId": "EMISSOR",
                                  "linhas": [
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": 10,
                                      "descontoValor": 1
                                    }
                                  ]
                                }
                                """.formatted(dataEmissao, cliente.getId(), mPagamento.getId(), dataEmissao, pendente.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipoDocumentoId").value("RCB"))
                .andExpect(jsonPath("$.dataValor").value(dataEmissao.toString()))
                .andExpect(jsonPath("$.numeroDocumento").value(1))
                .andExpect(jsonPath("$.atcud").value(atcudDocumentoFinanceiro))
                .andExpect(jsonPath("$.valorPagamentoBruto").value(10.000000))
                .andExpect(jsonPath("$.valorDescontoFinanceiro").value(1.000000))
                .andExpect(jsonPath("$.valorPagamentoLiquido").value(9.000000))
                .andExpect(jsonPath("$.mPagamentoId").value(mPagamento.getId()))
                .andExpect(jsonPath("$.emissorId").value("EMISSOR"))
                .andExpect(jsonPath("$.linhas[0].dataDocumento").value(dataEmissao.toString()))
                .andExpect(jsonPath("$.linhas[0].dataVencimento").value(dataVencimento.toString()))
                .andExpect(jsonPath("$.linhas[0].tipoDocumentoId").value("DCT"))
                .andExpect(jsonPath("$.linhas[0].numeroDocumento").value(1))
                .andExpect(jsonPath("$.linhas[0].serieDocumento").value("A"))
                .andExpect(jsonPath("$.linhas[0].valorDocumento").value(24.600000))
                .andExpect(jsonPath("$.linhas[0].valorPendenteAntes").value(24.600000))
                .andExpect(jsonPath("$.linhas[0].valorALiquidar").value(10.000000))
                .andExpect(jsonPath("$.linhas[0].descontoValor").value(1.000000))
                .andExpect(jsonPath("$.linhas[0].valorPagamentoLiquido").value(9.000000))
                .andExpect(jsonPath("$.linhas[0].novoValorPendente").value(14.600000))
                .andExpect(jsonPath("$.linhas[0].moedaId").value("EUR"))
                .andReturn()
                .getResponse()
                .getHeader("Location");

        com.ar2lda.fac.model.DocumentoFinanceiro documentoFinanceiro = documentoFinanceiroRepository.findAll().get(0);
        org.assertj.core.api.Assertions.assertThat(documentoFinanceiro.getCodigoValidacaoAt()).isEqualTo("RCB" + anoDocumentoFinanceiro);
        org.assertj.core.api.Assertions.assertThat(documentoFinanceiro.getAtcud()).isEqualTo(atcudDocumentoFinanceiro);

        mockMvc.perform(get(financeiroLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numeroDocumento").value(1));

        mockMvc.perform(get(financeiroLocation + "/impressao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empresa.nome").value("Empresa FAC"))
                .andExpect(jsonPath("$.empresa.nif").value("500000000"))
                .andExpect(jsonPath("$.documento.tipoDocumentoId").value("RCB"))
                .andExpect(jsonPath("$.documento.numeroDocumento").value(1))
                .andExpect(jsonPath("$.documento.atcud").value(atcudDocumentoFinanceiro))
                .andExpect(jsonPath("$.documento.valorPagamentoBruto").value(10.000000))
                .andExpect(jsonPath("$.documento.valorPagamentoLiquido").value(9.000000))
                .andExpect(jsonPath("$.documento.impresso").value(false))
                .andExpect(jsonPath("$.documento.linhas[0].tipoDocumentoId").value("DCT"))
                .andExpect(jsonPath("$.documento.linhas[0].numeroDocumento").value(1))
                .andExpect(jsonPath("$.documento.linhas[0].valorALiquidar").value(10.000000));

        mockMvc.perform(get(financeiroLocation + "/diagnostico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentoId").exists())
                .andExpect(jsonPath("$.referencia").value("RCB A/1"))
                .andExpect(jsonPath("$.temLinhas").value(true))
                .andExpect(jsonPath("$.podeAnular").value(true))
                .andExpect(jsonPath("$.totais.coerente").value(true))
                .andExpect(jsonPath("$.totais.cabecalhoValorPagamentoBruto").value(10.000000))
                .andExpect(jsonPath("$.totais.linhasValorALiquidar").value(10.000000))
                .andExpect(jsonPath("$.totais.cabecalhoValorPagamentoLiquido").value(9.000000))
                .andExpect(jsonPath("$.totais.linhasValorPagamentoLiquido").value(9.000000));

        mockMvc.perform(get(financeiroLocation + "/diagnostico/html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Relatorio de conferencia do documento financeiro")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Nao e documento fiscal")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("RCB A/1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("DCT A/1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("9.000000")));

        mockMvc.perform(get(documentoLocation + "/diagnostico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentoId").value(documento.getId()))
                .andExpect(jsonPath("$.referencia").value("DCT A/1"))
                .andExpect(jsonPath("$.estado").value("EMITIDO"))
                .andExpect(jsonPath("$.temLinhas").value(true))
                .andExpect(jsonPath("$.podeEmitir").value(false))
                .andExpect(jsonPath("$.podeAnular").value(false))
                .andExpect(jsonPath("$.liquidado").value(true))
                .andExpect(jsonPath("$.pendente.existe").value(true))
                .andExpect(jsonPath("$.pendente.valorPendente").value(14.600000))
                .andExpect(jsonPath("$.totais.coerente").value(true));

        mockMvc.perform(get("/pendentes/conta-corrente/clientes/" + cliente.getId() + "/diagnostico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clienteId").value(cliente.getId()))
                .andExpect(jsonPath("$.clienteNome").value("Cliente Documento"))
                .andExpect(jsonPath("$.totais[0].moedaId").value("EUR"))
                .andExpect(jsonPath("$.totais[0].documentos").value(1))
                .andExpect(jsonPath("$.totais[0].valorDocumento").value(24.600000))
                .andExpect(jsonPath("$.totais[0].valorRecebidoAtivo").value(9.000000))
                .andExpect(jsonPath("$.totais[0].valorRecebidoAnulado").value(0))
                .andExpect(jsonPath("$.totais[0].valorPendente").value(14.600000))
                .andExpect(jsonPath("$.documentos[0].estado").value("PARCIAL"))
                .andExpect(jsonPath("$.documentos[0].movimentos[0].documentoFinanceiroId").exists())
                .andExpect(jsonPath("$.documentos[0].movimentos[0].anulado").value(false));

        Pendente pendenteAtualizado = pendenteRepository.findById(pendente.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(pendenteAtualizado.getValorPendente()).isEqualByComparingTo("14.600000");
        org.assertj.core.api.Assertions.assertThat(documentoRepository.findById(documento.getId()).orElseThrow().isLiquidado()).isTrue();

        mockMvc.perform(post(documentoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Erro confirmado no documento\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "O documento nao pode ser anulado porque possui movimentos financeiros associados"
                ));

        mockMvc.perform(post(financeiroLocation + "/anular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anulado").value(true))
                .andExpect(jsonPath("$.atcud").value(atcudDocumentoFinanceiro));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("mostrarAnulados", "true")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].anulado").value(true));

        mockMvc.perform(get("/listagens/linhas-financeiras")
                        .param("dataInicial", "2026-01-01")
                        .param("dataFinal", "2026-12-31")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        Long documentoFinanceiroId = documentoId(financeiroLocation);
        org.assertj.core.api.Assertions.assertThat(auditoriaEventoRepository.findAll())
                .anyMatch(evento -> evento.getTipoEvento() == TipoAuditoriaEvento.DOCUMENTO_ANULADO
                        && "DOCUMENTO_FINANCEIRO".equals(evento.getEntidadeTipo())
                        && documentoFinanceiroId.toString().equals(evento.getEntidadeId())
                        && "Recebimento anulado".equals(evento.getDescricao()));

        Pendente pendenteReposto = pendenteRepository.findById(pendente.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(pendenteReposto.getValorPendente()).isEqualByComparingTo("24.600000");
        org.assertj.core.api.Assertions.assertThat(documentoRepository.findById(documento.getId()).orElseThrow().isLiquidado()).isFalse();

        mockMvc.perform(post(documentoLocation + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Documento substituido apos correcao\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANULADO"))
                .andExpect(jsonPath("$.anulado").value(true))
                .andExpect(jsonPath("$.atcud").value("DCT2026-1"));

        mockMvc.perform(get("/pendentes/conta-corrente/clientes/" + cliente.getId() + "/diagnostico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totais[0].valorRecebidoAtivo").value(0))
                .andExpect(jsonPath("$.totais[0].valorRecebidoAnulado").value(9.000000))
                .andExpect(jsonPath("$.totais[0].valorPendente").value(0.000000))
                .andExpect(jsonPath("$.documentos[0].estado").value("ANULADO"))
                .andExpect(jsonPath("$.documentos[0].movimentos[0].anulado").value(true));

        mockMvc.perform(post(financeiroLocation + "/anular"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cabecalhosComerciaisEFinanceirosSuportamVariasLinhas() throws Exception {
        Long primeiroDocumentoId = emitirDocumentoComercialComLinhas(1, 2);
        Long segundoDocumentoId = emitirDocumentoComercialComLinhas(4);

        org.assertj.core.api.Assertions.assertThat(
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(primeiroDocumentoId)
        ).hasSize(2);
        org.assertj.core.api.Assertions.assertThat(
                linhaDocumentoComercialRepository.findByDocumentoComercialIdOrderByNumeroLinha(segundoDocumentoId)
        ).hasSize(1);

        Pendente primeiroPendente = pendenteRepository.findByDocumentoComercialId(primeiroDocumentoId).orElseThrow();
        Pendente segundoPendente = pendenteRepository.findByDocumentoComercialId(segundoDocumentoId).orElseThrow();

        String financeiroLocation = mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoDocumentoId": "RCB",
                                  "serie": "A",
                                  "dataEmissao": "2026-06-06",
                                  "clienteId": %d,
                                  "moedaId": "EUR",
                                  "mPagamentoId": "%s",
                                  "emissorId": "EMISSOR",
                                  "linhas": [
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": 10,
                                      "descontoValor": 0
                                    },
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": 20,
                                      "descontoValor": 0
                                    }
                                  ]
                                }
                                """.formatted(cliente.getId(), mPagamento.getId(),
                                primeiroPendente.getId(), segundoPendente.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.valorPagamentoBruto").value(30.000000))
                .andExpect(jsonPath("$.valorPagamentoLiquido").value(30.000000))
                .andExpect(jsonPath("$.linhas.length()").value(2))
                .andExpect(jsonPath("$.linhas[0].pendenteId").value(primeiroPendente.getId()))
                .andExpect(jsonPath("$.linhas[0].novoValorPendente").value(26.900000))
                .andExpect(jsonPath("$.linhas[1].pendenteId").value(segundoPendente.getId()))
                .andExpect(jsonPath("$.linhas[1].novoValorPendente").value(29.200000))
                .andReturn()
                .getResponse()
                .getHeader("Location");

        org.assertj.core.api.Assertions.assertThat(
                pendenteRepository.findById(primeiroPendente.getId()).orElseThrow().getValorPendente()
        ).isEqualByComparingTo("26.900000");
        org.assertj.core.api.Assertions.assertThat(
                pendenteRepository.findById(segundoPendente.getId()).orElseThrow().getValorPendente()
        ).isEqualByComparingTo("29.200000");

        mockMvc.perform(post(financeiroLocation + "/anular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anulado").value(true));

        org.assertj.core.api.Assertions.assertThat(
                pendenteRepository.findById(primeiroPendente.getId()).orElseThrow().getValorPendente()
        ).isEqualByComparingTo("36.900000");
        org.assertj.core.api.Assertions.assertThat(
                pendenteRepository.findById(segundoPendente.getId()).orElseThrow().getValorPendente()
        ).isEqualByComparingTo("49.200000");
    }

    @Test
    void documentoFinanceiroNaoPermiteDataAnteriorAoUltimoDaSerie() throws Exception {
        String documentoLocation = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": 2,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        mockMvc.perform(post(documentoLocation + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        DocumentoComercial documento = documentoRepository.findAll().get(0);
        Pendente pendente = pendenteRepository.findByDocumentoComercialId(documento.getId()).orElseThrow();

        mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoDocumentoId": "RCB",
                                  "serie": "A",
                                  "dataEmissao": "2026-06-09",
                                  "clienteId": %d,
                                  "moedaId": "EUR",
                                  "mPagamentoId": "%s",
                                  "emissorId": "EMISSOR",
                                  "linhas": [
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": 5,
                                      "descontoValor": 0
                                    }
                                  ]
                                }
                                """.formatted(cliente.getId(), mPagamento.getId(), pendente.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dataEmissao").value("2026-06-09"));

        mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoDocumentoId": "RCB",
                                  "serie": "A",
                                  "dataEmissao": "2026-06-08",
                                  "clienteId": %d,
                                  "moedaId": "EUR",
                                  "mPagamentoId": "%s",
                                  "emissorId": "EMISSOR",
                                  "linhas": [
                                    {
                                      "pendenteId": %d,
                                      "valorALiquidar": 5,
                                      "descontoValor": 0
                                    }
                                  ]
                                }
                                """.formatted(cliente.getId(), mPagamento.getId(), pendente.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Data de emissao nao pode ser anterior ao ultimo documento financeiro emitido da serie"));
    }

    @Test
    void listaDocumentosFinanceirosComPaginacaoFiltrosESortSeguro() throws Exception {
        var primeiro = criarDocumentoFinanceiroParaListagem(1, LocalDate.of(2026, 1, 10), false);
        var segundo = criarDocumentoFinanceiroParaListagem(2, LocalDate.of(2026, 1, 20), false);
        var anulado = criarDocumentoFinanceiroParaListagem(3, LocalDate.of(2026, 1, 30), true);
        var ultimo = criarDocumentoFinanceiroParaListagem(4, LocalDate.of(2026, 2, 10), false);

        mockMvc.perform(get("/documentos-financeiros/resumos").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].id").value(ultimo.getId()))
                .andExpect(jsonPath("$.content[1].id").value(segundo.getId()))
                .andExpect(jsonPath("$.content[0].linhas").doesNotExist());

        mockMvc.perform(get("/documentos-financeiros/resumos").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(primeiro.getId()));

        mockMvc.perform(get("/documentos-financeiros/resumos")
                        .param("dataInicial", "2026-01-20")
                        .param("dataFinal", "2026-01-30")
                        .param("mostrarAnulados", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(anulado.getId()))
                .andExpect(jsonPath("$.content[1].id").value(segundo.getId()));

        mockMvc.perform(get("/documentos-financeiros/resumos").param("dataFinal", "2026-01-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(primeiro.getId()));

        mockMvc.perform(get("/documentos-financeiros/resumos").param("dataInicial", "2027-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));

        mockMvc.perform(get("/documentos-financeiros/resumos")
                        .param("mostrarAnulados", "true")
                        .param("sort", "id,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[0].id").value(primeiro.getId()));

        mockMvc.perform(get("/documentos-financeiros/resumos").param("sort", "cliente.nome,asc"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/documentos-financeiros/" + primeiro.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linhas").isArray());
    }

    private com.ar2lda.fac.model.DocumentoFinanceiro criarDocumentoFinanceiroParaListagem(
            long numero, LocalDate dataEmissao, boolean anulado) {
        var documento = new com.ar2lda.fac.model.DocumentoFinanceiro();
        documento.setCliente(cliente);
        documento.setTipoDocumento(tipoDocumentoRepository.findById("RCB").orElseThrow());
        documento.setSerie("A");
        documento.setNumeroDocumento(numero);
        documento.setDataEmissao(dataEmissao);
        documento.setDataValor(dataEmissao);
        documento.setMoeda(moedaRepository.findById("EUR").orElseThrow());
        documento.setValorPagamentoBruto(BigDecimal.valueOf(numero));
        documento.setValorDescontoFinanceiro(BigDecimal.ZERO);
        documento.setValorPagamentoLiquido(BigDecimal.valueOf(numero));
        documento.setMPagamento(mPagamento);
        documento.setDataHoraOperacao(dataEmissao.atStartOfDay().atOffset(ZoneOffset.UTC));
        documento.setEmissor(utilizadorRepository.findById("EMISSOR").orElseThrow());
        documento.setMomentoEmissao(dataEmissao.atStartOfDay().atOffset(ZoneOffset.UTC));
        documento.setAnulado(anulado);
        return documentoFinanceiroRepository.saveAndFlush(documento);
    }

    @Test
    void relacaoComercialPaginaEPesquisaQuinhentasEUmaLinhasSemPerderDocumento() throws Exception {
        Long documentoId = emitirDocumentoComercialComLinhas(1);
        DocumentoComercial documento = documentoRepository.findById(documentoId).orElseThrow();
        List<com.ar2lda.fac.model.LinhaDocumentoComercial> linhas = new ArrayList<>(500);
        for (int numeroLinha = 2; numeroLinha <= 501; numeroLinha++) {
            var linha = new com.ar2lda.fac.model.LinhaDocumentoComercial();
            linha.setDocumentoComercial(documento);
            linha.setNumeroLinha(numeroLinha);
            linha.setTipoLinha(com.ar2lda.fac.model.TipoLinhaDocumento.COMERCIAL);
            linha.setArtigo(artigo);
            linha.setDescricao("Relação comercial %03d".formatted(numeroLinha));
            linha.setQuantidade(BigDecimal.ONE);
            linha.setPrecoUnitario(BigDecimal.TEN);
            linha.setValorBruto(BigDecimal.TEN);
            linha.setTipoDesconto(com.ar2lda.fac.model.TipoDescontoLinha.VALOR);
            linha.setDesconto(BigDecimal.ZERO);
            linha.setValorDesconto(BigDecimal.ZERO);
            linha.setValorLinha(BigDecimal.TEN);
            linha.setTipoTaxaIva(artigo.getIvaVenda());
            linha.setPercentagemIva(BigDecimal.valueOf(23));
            linha.setPeso(BigDecimal.ONE);
            linhas.add(linha);
        }
        linhaDocumentoComercialRepository.saveAllAndFlush(linhas);

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "0").param("size", "20")
                        .param("sort", "numeroLinha,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(501))
                .andExpect(jsonPath("$.totalPages").value(26))
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "25").param("size", "20")
                        .param("sort", "numeroLinha,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId))
                .andExpect(jsonPath("$.content[0].linha.numeroLinha").value(501));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("q", "Relação comercial 501")
                        .param("page", "0").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.id").value(documentoId))
                .andExpect(jsonPath("$.content[0].linha.numeroLinha").value(501));

        mockMvc.perform(get("/listagens/linhas-comerciais")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("clienteIds", cliente.getId().toString())
                        .param("page", "10").param("size", "50")
                        .param("sort", "numeroLinha,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(501))
                .andExpect(jsonPath("$.totalPages").value(11))
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void listagensFinanceirasPaginamFiltramEOrdenamMaisDeQuinhentosRegistos() throws Exception {
        Long documentoComercialId = emitirDocumentoComercialComLinhas(1);
        Pendente pendente = pendenteRepository.findByDocumentoComercialId(documentoComercialId).orElseThrow();
        TipoDocumento tipoFinanceiro = tipoDocumentoRepository.findById("RCB").orElseThrow();
        Utilizador emissor = utilizadorRepository.findById("EMISSOR").orElseThrow();
        Moeda moeda = moedaRepository.findById("EUR").orElseThrow();
        LocalDate data = LocalDate.of(2026, 7, 1);

        List<DocumentoFinanceiro> documentos = new ArrayList<>(501);
        for (int index = 1; index <= 501; index++) {
            DocumentoFinanceiro documento = new DocumentoFinanceiro();
            documento.setCliente(cliente);
            documento.setTipoDocumento(tipoFinanceiro);
            documento.setSerie("A");
            documento.setNumeroDocumento(10_000L + index);
            documento.setDataEmissao(data);
            documento.setDataValor(data);
            documento.setMoeda(moeda);
            documento.setValorPagamentoBruto(BigDecimal.valueOf(index));
            documento.setValorDescontoFinanceiro(BigDecimal.ZERO);
            documento.setValorPagamentoLiquido(BigDecimal.valueOf(index));
            documento.setMPagamento(mPagamento);
            documento.setDataHoraOperacao(data.atStartOfDay().atOffset(ZoneOffset.UTC));
            documento.setEmissor(emissor);
            documento.setMomentoEmissao(data.atStartOfDay().atOffset(ZoneOffset.UTC));
            documentos.add(documento);
        }
        documentos = documentoFinanceiroRepository.saveAllAndFlush(documentos);

        List<LinhaDocumentoFinanceiro> linhas = new ArrayList<>(501);
        for (int index = 0; index < documentos.size(); index++) {
            BigDecimal valor = BigDecimal.valueOf(index + 1L);
            LinhaDocumentoFinanceiro linha = new LinhaDocumentoFinanceiro();
            linha.setDocumentoFinanceiro(documentos.get(index));
            linha.setNumeroLinha(1);
            linha.setPendente(pendente);
            linha.setDataDocumento(pendente.getDataDocumento());
            linha.setDataVencimento(pendente.getDataVencimento());
            linha.setTipoDocumento(pendente.getTipoDocumento());
            linha.setNumeroDocumento(pendente.getNumeroDocumento());
            linha.setSerieDocumento(pendente.getSerieDocumento());
            linha.setValorDocumento(valor);
            linha.setValorPendenteAntes(valor);
            linha.setValorALiquidar(valor);
            linha.setDescontoPercentual(BigDecimal.ZERO);
            linha.setDescontoValor(BigDecimal.ZERO);
            linha.setValorPagamentoLiquido(valor);
            linha.setNovoValorPendente(BigDecimal.ZERO);
            linha.setMoeda(moeda);
            linhas.add(linha);
        }
        linhaDocumentoFinanceiroRepository.saveAllAndFlush(linhas);

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "0").param("size", "20")
                        .param("sort", "numeroDocumento,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(501))
                .andExpect(jsonPath("$.totalPages").value(26))
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.content[0].numeroDocumento").value(10001));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "12").param("size", "20")
                        .param("sort", "numeroDocumento,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.content[0].numeroDocumento").value(10241));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "25").param("size", "20")
                        .param("sort", "numeroDocumento,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].numeroDocumento").value(10501));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("q", "10501").param("page", "0").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].numeroDocumento").value(10501));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "10").param("size", "50")
                        .param("sort", "numeroDocumento,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(501))
                .andExpect(jsonPath("$.totalPages").value(11))
                .andExpect(jsonPath("$.content", hasSize(1)));

        mockMvc.perform(get("/listagens/linhas-financeiras")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("q", "10501").param("page", "0").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documento.numeroDocumento").value(10501))
                .andExpect(jsonPath("$.content[0].linha.documentoComercialId").value(documentoComercialId))
                .andExpect(jsonPath("$.content[0].linha.pendenteId").value(pendente.getId()));

        mockMvc.perform(get("/listagens/linhas-financeiras")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("page", "10").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(501))
                .andExpect(jsonPath("$.totalPages").value(11))
                .andExpect(jsonPath("$.content", hasSize(1)));

        mockMvc.perform(get("/listagens/documentos-financeiros")
                        .param("dataInicial", "2026-01-01").param("dataFinal", "2026-12-31")
                        .param("sort", "campoInexistente,asc"))
                .andExpect(status().isBadRequest());
    }


    @Test
    void ftOriginKeepsPendingAuthoritativeAfterLegacyReceipt() throws Exception {
        Long id = emitirDocumentoComercialComLinhas(1);
        var pos = financialIsolationDb.queryForMap("select p.* from financial_position p join financial_document_origin o on o.position_id=p.id where o.document_id=?", id);
        org.assertj.core.api.Assertions.assertThat((BigDecimal)pos.get("original")).isEqualByComparingTo("12.30");
        org.assertj.core.api.Assertions.assertThat(pos.get("nature")).isEqualTo("DEBT");
        var pending=pendenteRepository.findByDocumentoComercialId(id).orElseThrow();
        mockMvc.perform(post("/documentos-financeiros").header("Idempotency-Key",java.util.UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"clienteId":%d,"tipoDocumentoId":"RCB","serie":"A","dataEmissao":"2026-06-06",
                 "moedaId":"EUR","mPagamentoId":"MDC","emissorId":"EMISSOR",
                 "linhas":[{"pendenteId":%d,"valorALiquidar":12.30,"descontoPercentual":0,"descontoValor":0}]}
                """.formatted(cliente.getId(),pending.getId())))
            .andExpect(status().isCreated());
        financialFixtureEntities.flush();
        org.assertj.core.api.Assertions.assertThat(financialIsolationDb.queryForObject("select valor_pendente from pendente where id=?",BigDecimal.class,pending.getId())).isEqualByComparingTo("0");
        org.assertj.core.api.Assertions.assertThat(financialIsolationDb.queryForObject("select available from financial_position where id=?",BigDecimal.class,pos.get("id"))).isEqualByComparingTo("12.30");
        org.assertj.core.api.Assertions.assertThat(financialQueries.byCommercialDocument(new com.ar2lda.fac.financial.FinancialCore.Scope(1,cliente.getId(),"EUR"),id).orElseThrow().residual()).isEqualByComparingTo("12.30");
        mockMvc.perform(get("/pendentes/clientes/{id}/abertos",cliente.getId())).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void financialQueryUsesDocumentIssueDateAndPreservesLegacyBalances() throws Exception {
        Long id=emitirDocumentoComercialComLinhas(1);
        financialFixtureEntities.flush();
        var scope=new com.ar2lda.fac.financial.FinancialCore.Scope(1,cliente.getId(),"EUR");
        var view=financialQueries.byCommercialDocument(scope,id).orElseThrow();
        var doc=view.commercialOrigin().orElseThrow();
        org.assertj.core.api.Assertions.assertThat(doc.documentId()).isEqualTo(id);
        org.assertj.core.api.Assertions.assertThat(doc.issueDate()).isEqualTo(LocalDate.of(2026,6,6));
        org.assertj.core.api.Assertions.assertThat(doc.dueDate()).isEqualTo(LocalDate.of(2026,7,6));
        org.assertj.core.api.Assertions.assertThat(doc.reference()).isNotBlank();
        org.assertj.core.api.Assertions.assertThat(view.residual()).isEqualByComparingTo("12.30");
        org.assertj.core.api.Assertions.assertThat(view.financialEffectDate()).contains(doc.issueDate());
        org.assertj.core.api.Assertions.assertThat(view.recordedAt()).isEqualTo(financialIsolationDb.queryForObject("select created_at from financial_position where id=?",java.sql.Timestamp.class,view.id()).toInstant());
        org.assertj.core.api.Assertions.assertThat(financialQueries.operation(scope,view.creationOperationId()).creationDocument()).contains(doc);
        org.assertj.core.api.Assertions.assertThat(financialQueries.byCommercialDocument(new com.ar2lda.fac.financial.FinancialCore.Scope(1,cliente.getId()+100000,"EUR"),id)).isEmpty();
        org.assertj.core.api.Assertions.assertThat(pendenteRepository.findByDocumentoComercialId(id).orElseThrow().getValorPendente()).isEqualByComparingTo("12.30");
    }

    private Long emitirDocumentoComercialComLinhas(int... quantidades) throws Exception {
        String location = mockMvc.perform(post("/documentos-comerciais")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documento": {
                                    "tipoDocumentoId": "DCT",
                                    "serie": "A",
                                    "dataEmissao": "2026-06-06",
                                    "clienteId": %d,
                                    "armazemCargaId": "%s",
                                    "pPagamentoId": "P30"
                                  },
                                  "linha": {
                                    "artigoId": "ARTLINHA",
                                    "quantidade": %d,
                                    "precoUnitario": 10
                                  }
                                }
                                """.formatted(cliente.getId(), armazem.getId(), quantidades[0])))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        for (int i = 1; i < quantidades.length; i++) {
            mockMvc.perform(post(location + "/linhas")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "artigoId": "ARTLINHA",
                                      "quantidade": %d,
                                      "precoUnitario": 10
                                    }
                                    """.formatted(quantidades[i])))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post(location + "/emitir")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "emissorId": "EMISSOR"
                                }
                                """))
                .andExpect(status().isOk());

        return Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
    }
    @Test
    void listaDocumentosComPaginacaoFiltrosPesquisaEVolumeAcimaDoLimiteAntigo() throws Exception {
        int previous = 0;
        for (int total : new int[]{0, 1, 20, 21, 50, 51, 100, 300, 301, 500}) {
            criarDocumentosParaListagem(previous + 1, total);
            mockMvc.perform(get("/documentos-comerciais").param("size", "50"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(total));
            previous = total;
        }

        mockMvc.perform(get("/documentos-comerciais").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(500))
                .andExpect(jsonPath("$.totalPages").value(25))
                .andExpect(jsonPath("$.content", hasSize(20)));
        mockMvc.perform(get("/documentos-comerciais").param("page", "15").param("size", "20"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(20)));
        mockMvc.perform(get("/documentos-comerciais").param("page", "9").param("size", "50"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(50)));
        mockMvc.perform(get("/documentos-comerciais").param("search", "Cliente Documento 301"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/documentos-comerciais").param("estado", "EMITIDO"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(250));
        mockMvc.perform(get("/documentos-comerciais").param("dataEmissao", "2026-01-21"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(17));
        mockMvc.perform(get("/documentos-comerciais").param("sort", "campoInexistente,asc"))
                .andExpect(status().isBadRequest());
    }

    private void criarDocumentosParaListagem(int inicio, int total) {
        TipoDocumento tipo = tipoDocumentoRepository.findById("DCT").orElseThrow();
        Moeda moeda = moedaRepository.findById("EUR").orElseThrow();
        RIva riva = rIvaRepository.findById("CON").orElseThrow();
        Transporte transporte = transporteRepository.findById("DCT").orElseThrow();
        ArrayList<DocumentoComercial> documentos = new ArrayList<>(Math.max(0, total - inicio + 1));
        for (int index = inicio; index <= total; index++) {
            DocumentoComercial documento = new DocumentoComercial();
            documento.setTipoDocumento(tipo);
            documento.setSerie("A");
            documento.setDataEmissao(LocalDate.of(2026, 1, 1).plusDays(index % 30));
            documento.setDataVencimento(LocalDate.of(2026, 2, 1).plusDays(index % 30));
            documento.setCliente(cliente);
            documento.setClienteNome("Cliente Documento " + index);
            documento.setClienteNif("500" + String.format("%06d", index));
            documento.setClienteMorada("Rua " + index);
            documento.setClienteCodPostal("3750-004");
            documento.setClienteLocalidade("Agueda");
            documento.setClientePais("PT");
            documento.setDataCarga(documento.getDataEmissao());
            documento.setArmazemCarga(armazem);
            documento.setCargaNome(armazem.getNome());
            documento.setCargaMorada(armazem.getMorada());
            documento.setCargaCodPostal("3750-004");
            documento.setCargaLocalidade(armazem.getLocalidade());
            documento.setCargaPais("PT");
            documento.setMoeda(moeda);
            documento.setRiva(riva);
            documento.setPPagamento(pPagamento);
            documento.setMPagamento(mPagamento);
            documento.setTransporte(transporte);
            documento.setEstado(index % 2 == 0 ? com.ar2lda.fac.model.EstadoDocumentoComercial.EMITIDO : com.ar2lda.fac.model.EstadoDocumentoComercial.RASCUNHO);
            documento.setValorTotal(BigDecimal.valueOf(index));
            documentos.add(documento);
        }
        if (!documentos.isEmpty()) documentoRepository.saveAllAndFlush(documentos);
    }
}
