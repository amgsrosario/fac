package com.ar2lda.fac.service;

import com.ar2lda.fac.controller.dto.DocumentoFinanceiroCreateDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroDiagnosticoDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroDiagnosticoTotaisDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroImpressaoDto;
import com.ar2lda.fac.controller.dto.DocumentoFinanceiroResumoDto;
import com.ar2lda.fac.controller.dto.LinhaDocumentoFinanceiroCreateDto;
import com.ar2lda.fac.controller.dto.LinhaDocumentoFinanceiroDto;
import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.exception.NotFoundException;
import com.ar2lda.fac.mapper.DocumentoFinanceiroMapper;
import com.ar2lda.fac.mapper.EmpresaMapper;
import com.ar2lda.fac.mapper.ClienteMapper;
import com.ar2lda.fac.model.Cliente;
import com.ar2lda.fac.model.DocumentoFinanceiro;
import com.ar2lda.fac.model.Empresa;
import com.ar2lda.fac.model.LinhaDocumentoFinanceiro;
import com.ar2lda.fac.model.MPagamento;
import com.ar2lda.fac.model.Moeda;
import com.ar2lda.fac.model.Pendente;
import com.ar2lda.fac.model.SerieId;
import com.ar2lda.fac.model.TipoDocumento;
import com.ar2lda.fac.model.Utilizador;
import com.ar2lda.fac.model.TipoAuditoriaEvento;
import com.ar2lda.fac.repository.ClienteRepository;
import com.ar2lda.fac.repository.DocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.EmpresaRepository;
import com.ar2lda.fac.repository.LinhaDocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.MPagamentoRepository;
import com.ar2lda.fac.repository.MoedaRepository;
import com.ar2lda.fac.repository.PendenteRepository;
import com.ar2lda.fac.repository.SerieRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentoFinanceiroService {

    @org.springframework.beans.factory.annotation.Value("${fac.demo.saft.ft-only:false}")
    private boolean demoSaftFtOnly;

    @org.springframework.beans.factory.annotation.Value("${fac.demo.saft.receipts-enabled:false}")
    private boolean demoSaftReceiptsEnabled;

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);

    private final DocumentoFinanceiroRepository documentoRepository;
    private final EmpresaRepository empresaRepository;
    private final LinhaDocumentoFinanceiroRepository linhaRepository;
    private final PendenteRepository pendenteRepository;
    private final ClienteRepository clienteRepository;
    private final TipoDocumentoService tipoDocumentoService;
    private final SerieRepository serieRepository;
    private final MoedaRepository moedaRepository;
    private final MPagamentoRepository mPagamentoRepository;
    private final CurrentUserService currentUserService;
    private final SerieService serieService;
    private final AtcudService atcudService;
    private final FiscalQrService fiscalQrService;
    private final DocumentoFinanceiroMapper mapper;
    private final EmpresaMapper empresaMapper;
    private final ClienteMapper clienteMapper;
    private final AuditoriaService auditoriaService;
    private final com.ar2lda.fac.financial.FinancialCircuitGuard circuitGuard;
    private final jakarta.persistence.EntityManager entityManager;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    private final org.springframework.jdbc.core.JdbcTemplate db;

    /** Serializa repetições da mesma emissão sem transferir a autoridade para FinancialCore. */
    @Transactional
    public DocumentoFinanceiroDto createIdempotent(java.util.UUID requestId, DocumentoFinanceiroCreateDto dto) {
        if (requestId == null) throw new BadRequestException("Identificador do pedido de recibo obrigatório");
        String actor = currentUserService.resolve(dto.emissorId(), "emitir documento financeiro").getCodigo();
        String resumo=resumoPedido(dto);
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))", "LEGACY_RC_REQUEST:"+requestId);
        var existentes=db.queryForList("select utilizador_codigo,resumo_pedido,documento_id from recibo_pedido_idempotente where id=?",requestId);
        if (!existentes.isEmpty()) {
            var anterior=existentes.getFirst();
            if (!actor.equals(anterior.get("utilizador_codigo")) || !resumo.equals(anterior.get("resumo_pedido")))
                throw new com.ar2lda.fac.exception.ConflictException("Identificador de pedido já usado com outros dados ou utilizador");
            return getById(((Number)anterior.get("documento_id")).longValue());
        }
        if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from recibo_pedido_encerrado where id=?)",Boolean.class,requestId)))
            throw new com.ar2lda.fac.exception.ConflictException("Pedido de recibo encerrado sem emissão");
        DocumentoFinanceiroDto criado=create(dto);
        db.update("insert into recibo_pedido_idempotente(id,utilizador_codigo,resumo_pedido,documento_id) values (?,?,?,?)",
                requestId,actor,resumo,criado.id());
        return criado;
    }

    private String resumoPedido(DocumentoFinanceiroCreateDto dto) {
        try {
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(objectMapper.writeValueAsBytes(dto)));
        } catch (java.security.GeneralSecurityException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível identificar o pedido de recibo",e);
        }
    }

    public record SituacaoPedido(String estado, DocumentoFinanceiroDto recibo) {}

    /** Consulta serializada; nunca expõe recibos associados a outro utilizador. */
    @Transactional
    public SituacaoPedido consultarPedido(java.util.UUID requestId, DocumentoFinanceiroCreateDto dto) {
        String actor=currentUserService.resolve(dto.emissorId(), "consultar pedido de recibo").getCodigo();
        String resumo=resumoPedido(dto);
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))", "LEGACY_RC_REQUEST:"+requestId);
        var existentes=db.queryForList("select utilizador_codigo,resumo_pedido,documento_id from recibo_pedido_idempotente where id=?",requestId);
        if (existentes.isEmpty()) {
            db.update("insert into recibo_pedido_encerrado(id,utilizador_codigo) values (?,?) on conflict do nothing",requestId,actor);
            String titular=db.queryForObject("select utilizador_codigo from recibo_pedido_encerrado where id=?",String.class,requestId);
            return new SituacaoPedido(actor.equals(titular) ? "NAO_REGISTADO" : "INDETERMINADO",null);
        }
        var anterior=existentes.getFirst();
        if (!actor.equals(anterior.get("utilizador_codigo"))) return new SituacaoPedido("INDETERMINADO",null);
        DocumentoFinanceiroDto recibo=getById(((Number)anterior.get("documento_id")).longValue());
        return new SituacaoPedido(resumo.equals(anterior.get("resumo_pedido")) ? "CONFIRMADO" : "OUTRO_PEDIDO",recibo);
    }

    @Transactional
    public DocumentoFinanceiroDto create(DocumentoFinanceiroCreateDto dto) {
        if (demoSaftFtOnly && !demoSaftReceiptsEnabled) throw new BadRequestException("Candidata SAF-T demo: recibos não estão habilitados no âmbito FT/EUR");
        if (dto.linhas() == null) throw new BadRequestException("Linhas do recibo obrigatórias");
        if (dto.linhas().isEmpty() && dto.valorRecebido() == null)
            throw new BadRequestException("Indique facturas ou um valor recebido por conta");
        Cliente cliente = findCliente(dto.clienteId());
        TipoDocumento tipoDocumento = tipoDocumentoService.lockConfiguration(dto.tipoDocumentoId());
        validateSerie(dto.tipoDocumentoId(), dto.serie());
        validateDataEmissao(dto.tipoDocumentoId(), dto.serie(), dto.dataEmissao());
        Moeda moeda = findMoeda(dto.moedaId());
        MPagamento mPagamento = findMPagamento(dto.mPagamentoId());
        Utilizador emissor = currentUserService.resolve(dto.emissorId(), "emitir documento financeiro");

        // Acquire all debt identities in the same order as the internal issuer.
        // The original input order and legacy monetary calculations remain unchanged.
        dto.linhas().stream().map(LinhaDocumentoFinanceiroCreateDto::pendenteId)
                .distinct().sorted().forEach(id -> {
                    Pendente pending = findPendente(id);
                    validatePendente(cliente, moeda, pending);
                    circuitGuard.requireLegacyEligible(id);
                    if ("RC".equals(tipoDocumento.getCodigoFiscal())) ReceiptValueDate.validate(dto, pending);
                });

        DocumentoFinanceiro documento = new DocumentoFinanceiro();
        documento.setCliente(cliente);
        documento.setTipoDocumento(tipoDocumento);
        documento.setSerie(dto.serie());
        SerieNumeracao numeracao = serieService.proximoNumeroParaEmissao(dto.tipoDocumentoId(), dto.serie());
        documento.setNumeroDocumento(numeracao.numeroSequencial());
        documento.atribuirAtcud(
                numeracao.codigoValidacaoAt(),
                atcudService.gerar(numeracao.codigoValidacaoAt(), numeracao.numeroSequencial())
        );
        documento.setDataEmissao(dto.dataEmissao());
        documento.setDataValor("RC".equals(tipoDocumento.getCodigoFiscal()) ? ReceiptValueDate.effective(dto) : null);
        documento.setMoeda(moeda);
        documento.setMPagamento(mPagamento);
        documento.setDataHoraOperacao(dto.dataHoraOperacao() != null ? dto.dataHoraOperacao() : OffsetDateTime.now());
        documento.setEmissor(emissor);
        documento.setMomentoEmissao(OffsetDateTime.now());
        documento.setObservacoes(dto.observacoes());
        Empresa empresaEmitente = empresaRepository.findById(Empresa.EMPRESA_ID)
                .orElseThrow(() -> new NotFoundException("Empresa proprietaria nao encontrada"));
        try {
            documento.conservarEmitente(objectMapper.writeValueAsString(java.util.Map.of("versao", 1, "emitente", empresaMapper.toDTO(empresaEmitente))));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível conservar o emitente do recibo", e);
        }
        documento = documentoRepository.save(documento);

        BigDecimal valorPagamentoBruto = ZERO;
        BigDecimal valorDescontoFinanceiro = ZERO;
        BigDecimal valorPagamentoLiquido = ZERO;

        int numeroLinha = 1;
        for (LinhaDocumentoFinanceiroCreateDto linhaDto : dto.linhas()) {
            LinhaDocumentoFinanceiro linha = criarLinha(documento, cliente, moeda, linhaDto, numeroLinha++);
            valorPagamentoBruto = valorPagamentoBruto.add(linha.getValorALiquidar());
            valorDescontoFinanceiro = valorDescontoFinanceiro.add(linha.getDescontoValor());
            valorPagamentoLiquido = valorPagamentoLiquido.add(linha.getValorPagamentoLiquido());
        }

        BigDecimal porConta = ZERO;
        if (dto.valorRecebido() != null) {
            if (!"RC".equals(tipoDocumento.getCodigoFiscal()) || !"EUR".equals(moeda.getId()))
                throw new BadRequestException("Recebimento por conta disponível apenas para recibos em euros");
            if (ReceiptValueDate.effective(dto).isAfter(dto.dataEmissao()))
                throw new BadRequestException("Data Valor não pode ser posterior à emissão do recibo");
            try {
                porConta = com.ar2lda.fac.financial.RecebimentoPorContaAllocation
                        .distribuir(dto.valorRecebido(), valorPagamentoLiquido,
                                Boolean.TRUE.equals(dto.confirmadoPorConta())).porConta();
            } catch (IllegalArgumentException ex) { throw new BadRequestException(ex.getMessage()); }
        }
        documento.setValorPagamentoBruto(valorPagamentoBruto.add(porConta).setScale(6, RoundingMode.HALF_UP));
        documento.setValorDescontoFinanceiro(valorDescontoFinanceiro.setScale(6, RoundingMode.HALF_UP));
        documento.setValorPagamentoLiquido(valorPagamentoLiquido.add(porConta).setScale(6, RoundingMode.HALF_UP));
        if (porConta.signum() > 0) {
            db.update("insert into recebimento_por_conta(documento_financeiro_id,valor) values (?,?)", documento.getId(), porConta);
        }
        atribuirQrFiscal(documento);
        documento = documentoRepository.save(documento);

        auditoriaService.registarComo(TipoAuditoriaEvento.RECEBIMENTO_REGISTADO, "DOCUMENTO_FINANCEIRO",
                documento.getId(), emissor, com.ar2lda.fac.model.ResultadoAuditoria.SUCESSO,
                referencia(documento), "Recebimento registado",
                "{\"versao\":1,\"valor\":" + documento.getValorPagamentoLiquido().toPlainString() + "}");

        return toDTO(documento);
    }

    public Page<DocumentoFinanceiroDto> list(Pageable pageable) {
        return documentoRepository.findAll(pageable).map(this::toDTO);
    }

    public Page<DocumentoFinanceiroResumoDto> listResumos(LocalDate dataInicial, LocalDate dataFinal,
                                                          boolean mostrarAnulados, Pageable pageable) {
        if (dataInicial != null && dataFinal != null && dataInicial.isAfter(dataFinal)) {
            throw new ResponseStatusException(BAD_REQUEST, "Data inicial não pode ser posterior à data final");
        }
        Sort sort = pageable.getSort().isSorted()
                ? validatedSort(pageable.getSort())
                : Sort.by(Sort.Order.desc("dataEmissao"), Sort.Order.desc("id"));
        if (sort.getOrderFor("id") == null) {
            sort = sort.and(Sort.by(Sort.Order.desc("id")));
        }
        Pageable safePageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
        return documentoRepository.findResumos(dataInicial, dataFinal, mostrarAnulados, safePageable);
    }

    private Sort validatedSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!java.util.Set.of("id", "dataEmissao").contains(order.getProperty())) {
                throw new ResponseStatusException(BAD_REQUEST, "Ordenação não suportada: " + order.getProperty());
            }
        }
        return sort;
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public DocumentoFinanceiroDto getById(Long id) {
        return toDTO(findDocumento(id));
    }

    public DocumentoFinanceiroImpressaoDto getImpressao(Long id) {
        DocumentoFinanceiro documento = findDocumento(id);
        com.ar2lda.fac.controller.dto.EmpresaDto emitente;
        if (documento.getEmitenteSnapshotJson() == null) {
            throw new com.ar2lda.fac.exception.ConflictException(
                    "Reimpressão indisponível: identidade histórica do emitente não comprovada");
        } else {
            try {
                var snapshot = objectMapper.readTree(documento.getEmitenteSnapshotJson());
                if (snapshot == null || snapshot.path("versao").asInt(-1) != 1 || !snapshot.path("emitente").isObject())
                    throw new IllegalStateException("Versão ou dados do emitente inválidos");
                emitente = objectMapper.treeToValue(snapshot.path("emitente"), com.ar2lda.fac.controller.dto.EmpresaDto.class);
                if (emitente == null) throw new IllegalStateException("Snapshot do emitente vazio");
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new IllegalStateException("Snapshot do emitente ilegível", e);
            }
        }
        return new DocumentoFinanceiroImpressaoDto(
                emitente,
                clienteMapper.toDTO(documento.getCliente()),
                toDTO(documento)
        );
    }

    @Transactional
    public void marcarComoImpresso(Long id) {
        DocumentoFinanceiro documento = findDocumento(id);
        documento.setImpresso(true);
    }

    public DocumentoFinanceiroDiagnosticoDto getDiagnostico(Long id) {
        DocumentoFinanceiro documento = findDocumento(id);
        List<LinhaDocumentoFinanceiro> linhas = linhaRepository.findByDocumentoFinanceiroIdOrderByNumeroLinha(documento.getId());

        BigDecimal linhasValorALiquidar = ZERO;
        BigDecimal linhasValorDesconto = ZERO;
        BigDecimal linhasValorPagamentoLiquido = ZERO;
        boolean temMovimentosPosteriores = false;

        for (LinhaDocumentoFinanceiro linha : linhas) {
            linhasValorALiquidar = linhasValorALiquidar.add(linha.getValorALiquidar());
            linhasValorDesconto = linhasValorDesconto.add(linha.getDescontoValor());
            linhasValorPagamentoLiquido = linhasValorPagamentoLiquido.add(linha.getValorPagamentoLiquido());
            if (linha.getPendente().getValorPendente().compareTo(linha.getNovoValorPendente()) != 0) {
                temMovimentosPosteriores = true;
            }
        }

        BigDecimal porConta = db.queryForObject("select coalesce((select valor from recebimento_por_conta where documento_financeiro_id=?),0)", BigDecimal.class, id);
        Long aplicacoesConta = db.queryForObject("select count(*) from recebimento_por_conta_aplicacao where documento_financeiro_id=?", Long.class, id);
        linhasValorALiquidar = linhasValorALiquidar.add(porConta);
        linhasValorPagamentoLiquido = linhasValorPagamentoLiquido.add(porConta);
        DocumentoFinanceiroDiagnosticoTotaisDto totais = new DocumentoFinanceiroDiagnosticoTotaisDto(
                scale6(documento.getValorPagamentoBruto()),
                scale6(linhasValorALiquidar),
                scale6(documento.getValorDescontoFinanceiro()),
                scale6(linhasValorDesconto),
                scale6(documento.getValorPagamentoLiquido()),
                scale6(linhasValorPagamentoLiquido),
                sameAmount(documento.getValorPagamentoBruto(), linhasValorALiquidar)
                        && sameAmount(documento.getValorDescontoFinanceiro(), linhasValorDesconto)
                        && sameAmount(documento.getValorPagamentoLiquido(), linhasValorPagamentoLiquido)
        );

        List<String> alertas = new ArrayList<>();
        List<String> bloqueios = new ArrayList<>();

        if (linhas.isEmpty() && porConta.signum() == 0) {
            bloqueios.add("Documento financeiro sem linhas ou valor por conta");
        }
        if (aplicacoesConta != null && aplicacoesConta > 0) {
            bloqueios.add("Recebimento por conta utilizado exige estorno próprio antes da anulação");
        }
        if (!totais.coerente()) {
            alertas.add("Totais do cabecalho diferem dos totais calculados pelas linhas");
        }
        if (documento.isAnulado()) {
            bloqueios.add("Documento financeiro anulado");
        }
        if (temMovimentosPosteriores && !documento.isAnulado()) {
            bloqueios.add("Documento financeiro nao pode ser anulado porque ha movimentos posteriores nos pendentes");
        }

        return new DocumentoFinanceiroDiagnosticoDto(
                documento.getId(),
                referencia(documento),
                documento.isAnulado(),
                documento.isImpresso(),
                !linhas.isEmpty() || porConta.signum() > 0,
                bloqueios.isEmpty(),
                totais,
                alertas,
                bloqueios
        );
    }

    public String getDiagnosticoHtml(Long id) {
        DocumentoFinanceiro documento = findDocumento(id);
        DocumentoFinanceiroImpressaoDto impressao = documento.getEmitenteSnapshotJson() == null ? null : getImpressao(id);
        DocumentoFinanceiroDto dados = impressao == null ? toDTO(documento) : impressao.documento();
        DocumentoFinanceiroDiagnosticoDto diagnostico = getDiagnostico(id);

        StringBuilder html = new StringBuilder();
        html.append("""
                <!doctype html>
                <html lang="pt">
                <head>
                  <meta charset="utf-8">
                  <title>Relatorio de conferencia do documento financeiro</title>
                  <style>
                    body { font-family: Arial, sans-serif; margin: 32px; color: #222; }
                    h1 { margin-bottom: 4px; }
                    h2 { margin-top: 28px; border-bottom: 1px solid #ddd; padding-bottom: 6px; }
                    table { width: 100%; border-collapse: collapse; margin-top: 12px; }
                    th, td { border: 1px solid #ddd; padding: 8px; text-align: left; }
                    th { background: #f3f3f3; }
                    .aviso { background: #fff3cd; border: 1px solid #ffe69c; padding: 12px; margin: 16px 0; }
                    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
                    .card { border: 1px solid #ddd; padding: 12px; }
                    .label { font-weight: bold; }
                    .ok { color: #146c43; font-weight: bold; }
                    .erro { color: #b02a37; font-weight: bold; }
                  </style>
                </head>
                <body>
                <h1>Relatorio de conferencia do documento financeiro</h1>
                <div class="aviso">Nao e documento fiscal. Este relatorio serve apenas para validar dados, linhas, totais e pendentes antes de implementar a impressao definitiva.</div>
                """);

        if (impressao == null) {
            html.append("<div class=\"aviso\">Identidade histórica do emitente não comprovada.</div>");
        } else {
            appendEmpresa(html, impressao.empresa());
        }
        appendDocumento(html, dados, diagnostico);
        appendLinhas(html, dados.linhas());
        appendTotais(html, diagnostico.totais());
        appendMensagens(html, "Alertas", diagnostico.alertas());
        appendMensagens(html, "Bloqueios", diagnostico.bloqueios());

        html.append("""
                </body>
                </html>
                """);
        return html.toString();
    }

    @Transactional
    public DocumentoFinanceiroDto anular(Long id) {
        DocumentoFinanceiro documento = findDocumento(id);
        List<LinhaDocumentoFinanceiro> linhas = linhaRepository.findByDocumentoFinanceiroIdOrderByNumeroLinha(documento.getId());
        // Share the pending-first ordering with receipt issuance and invoice cancellation.
        // Refresh after the lock so that a later movement committed while waiting is visible.
        linhas.stream().map(l -> l.getPendente().getId()).distinct().sorted().forEach(pendenteId -> {
            Pendente pendente = findPendente(pendenteId);
            entityManager.refresh(pendente, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        });
        entityManager.refresh(documento, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (documento.isAnulado()) {
            throw new BadRequestException("Documento financeiro ja se encontra anulado");
        }
        for (LinhaDocumentoFinanceiro linha : linhas) {
            Pendente pendente = linha.getPendente();
            if (pendente.getValorPendente().compareTo(linha.getNovoValorPendente()) != 0) {
                throw new BadRequestException("Documento financeiro nao pode ser anulado porque o pendente teve movimentos posteriores");
            }
        }

        documento.setAnulado(true);
        documento = documentoRepository.save(documento);

        for (LinhaDocumentoFinanceiro linha : linhas) {
            Pendente pendente = linha.getPendente();
            pendente.setValorPendente(linha.getValorPendenteAntes());
            boolean temOutrasLiquidacoes = linhaRepository.existsOtherActiveLinesForDocumentoComercial(
                    pendente.getDocumentoComercial().getId(),
                    documento.getId()
            );
            pendente.getDocumentoComercial().setLiquidado(temOutrasLiquidacoes);
            pendenteRepository.save(pendente);
        }

        Utilizador utilizador = currentUserService.currentUserOrNull();
        auditoriaService.registarComo(TipoAuditoriaEvento.DOCUMENTO_ANULADO, "DOCUMENTO_FINANCEIRO",
                documento.getId(), utilizador, com.ar2lda.fac.model.ResultadoAuditoria.SUCESSO,
                referencia(documento), "Recebimento anulado",
                "{\"versao\":1,\"valor\":" + documento.getValorPagamentoLiquido().toPlainString() + "}");

        return toDTO(documento);
    }

    private LinhaDocumentoFinanceiro criarLinha(DocumentoFinanceiro documento, Cliente cliente, Moeda moeda,
                                                LinhaDocumentoFinanceiroCreateDto dto, int numeroLinha) {
        Pendente pendente = findPendente(dto.pendenteId());
        validatePendente(cliente, moeda, pendente);

        BigDecimal valorALiquidar = scale6(dto.valorALiquidar());
        BigDecimal descontoPercentual = dto.descontoPercentual() != null ? scale6(dto.descontoPercentual()) : null;
        BigDecimal descontoValor = calcularDescontoValor(valorALiquidar, descontoPercentual, dto.descontoValor());
        if (descontoValor.compareTo(valorALiquidar) > 0) {
            throw new BadRequestException("Desconto financeiro nao pode ser superior ao valor a liquidar");
        }
        if (valorALiquidar.compareTo(pendente.getValorPendente()) > 0) {
            throw new BadRequestException("Valor a liquidar nao pode ser superior ao valor pendente");
        }

        BigDecimal valorPendenteAntes = pendente.getValorPendente().setScale(6, RoundingMode.HALF_UP);
        BigDecimal novoValorPendente = valorPendenteAntes.subtract(valorALiquidar).setScale(6, RoundingMode.HALF_UP);

        LinhaDocumentoFinanceiro linha = new LinhaDocumentoFinanceiro();
        linha.setDocumentoFinanceiro(documento);
        linha.setNumeroLinha(numeroLinha);
        linha.setPendente(pendente);
        linha.setDataDocumento(pendente.getDataDocumento());
        linha.setDataVencimento(pendente.getDataVencimento());
        linha.setTipoDocumento(pendente.getTipoDocumento());
        linha.setNumeroDocumento(pendente.getNumeroDocumento());
        linha.setSerieDocumento(pendente.getSerieDocumento());
        linha.setValorDocumento(pendente.getValorDocumento());
        linha.setValorPendenteAntes(valorPendenteAntes);
        linha.setValorALiquidar(valorALiquidar);
        linha.setDescontoPercentual(descontoPercentual);
        linha.setDescontoValor(descontoValor);
        linha.setValorPagamentoLiquido(valorALiquidar.subtract(descontoValor).setScale(6, RoundingMode.HALF_UP));
        linha.setNovoValorPendente(novoValorPendente);
        linha.setMoeda(pendente.getMoeda());
        linha = linhaRepository.save(linha);

        pendente.setValorPendente(novoValorPendente);
        pendente.getDocumentoComercial().setLiquidado(true);
        pendenteRepository.save(pendente);

        return linha;
    }

    private BigDecimal calcularDescontoValor(BigDecimal valorALiquidar, BigDecimal descontoPercentual, BigDecimal descontoValor) {
        if (descontoValor != null) {
            return scale6(descontoValor);
        }
        if (descontoPercentual == null) {
            return ZERO;
        }
        if (descontoPercentual.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BadRequestException("Desconto percentual nao pode ser superior a 100");
        }
        return valorALiquidar.multiply(descontoPercentual)
                .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
    }

    private void validatePendente(Cliente cliente, Moeda moeda, Pendente pendente) {
        if (!pendente.getCliente().getId().equals(cliente.getId())) {
            throw new BadRequestException("Pendente nao pertence ao cliente do documento financeiro");
        }
        if (!pendente.getMoeda().getId().equals(moeda.getId())) {
            throw new BadRequestException("Pendente tem moeda diferente do documento financeiro");
        }
        if (pendente.getValorPendente().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Pendente ja se encontra liquidado");
        }
    }

    private DocumentoFinanceiroDto toDTO(DocumentoFinanceiro documento) {
        List<LinhaDocumentoFinanceiro> linhas = linhaRepository.findByDocumentoFinanceiroIdOrderByNumeroLinha(documento.getId());
        return mapper.toDTO(documento, linhas);
    }

    private DocumentoFinanceiro findDocumento(Long id) {
        return documentoRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Documento financeiro nao encontrado: " + id));
    }

    private void atribuirQrFiscal(DocumentoFinanceiro documento) {
        Empresa empresa = empresaRepository.findById(Empresa.EMPRESA_ID)
                .orElseThrow(() -> new NotFoundException("Empresa proprietaria nao encontrada"));
        DocumentoFinanceiroImpressaoDto impressao = new DocumentoFinanceiroImpressaoDto(
                empresaMapper.toDTO(empresa),
                clienteMapper.toDTO(documento.getCliente()),
                toDTO(documento)
        );
        fiscalQrService.buildDocumentoFinanceiro(impressao)
                .ifPresent(qr -> documento.atribuirQrFiscal(qr.payload(), qr.version()));
    }

    private Cliente findCliente(Long id) {
        return clienteRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Cliente nao encontrado: " + id));
    }

    private void validateSerie(String tipoDocumentoId, String serie) {
        if (!serieRepository.existsById(new SerieId(tipoDocumentoId, serie))) {
            throw new NotFoundException("Serie nao encontrada: " + tipoDocumentoId + "/" + serie);
        }
    }

    private void validateDataEmissao(String tipoDocumentoId, String serie, java.time.LocalDate dataEmissao) {
        java.time.LocalDate ultimaData = documentoRepository.findUltimaDataEmissao(tipoDocumentoId, serie);
        if (ultimaData != null && dataEmissao.isBefore(ultimaData)) {
            throw new BadRequestException("Data de emissao nao pode ser anterior ao ultimo documento financeiro emitido da serie");
        }
    }

    private Moeda findMoeda(String id) {
        return moedaRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Moeda nao encontrada: " + id));
    }

    private MPagamento findMPagamento(String id) {
        return mPagamentoRepository.findById(id.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Modo de pagamento nao encontrado: " + id));
    }

    private Pendente findPendente(Long id) {
        return pendenteRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Pendente nao encontrado: " + id));
    }

    private BigDecimal scale6(BigDecimal value) {
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private boolean sameAmount(BigDecimal first, BigDecimal second) {
        return scale6(first).compareTo(scale6(second)) == 0;
    }

    private String referencia(DocumentoFinanceiro documento) {
        return documento.getTipoDocumento().getId() + " " + documento.getSerie() + "/" + documento.getNumeroDocumento();
    }

    private void appendEmpresa(StringBuilder html, com.ar2lda.fac.controller.dto.EmpresaDto empresa) {
        html.append("<h2>Empresa</h2><div class=\"card\">");
        appendLine(html, "Nome", empresa.nome());
        appendLine(html, "NIF", empresa.nif());
        appendLine(html, "Morada", empresa.morada());
        appendLine(html, "Codigo postal", empresa.codPostalId());
        appendLine(html, "Localidade", empresa.localidade());
        appendLine(html, "Pais", empresa.paisId());
        html.append("</div>");
    }

    private void appendDocumento(StringBuilder html, DocumentoFinanceiroDto documento, DocumentoFinanceiroDiagnosticoDto diagnostico) {
        html.append("<h2>Documento</h2><div class=\"grid\"><div class=\"card\">");
        appendLine(html, "Referencia", diagnostico.referencia());
        appendLine(html, "Cliente", documento.clienteId());
        appendLine(html, "Data emissao", documento.dataEmissao());
        appendLine(html, "Moeda", documento.moedaId());
        appendLine(html, "Modo pagamento", documento.mPagamentoId());
        appendLine(html, "Emissor", documento.emissorId());
        html.append("</div><div class=\"card\">");
        appendLine(html, "Anulado", diagnostico.anulado() ? "Sim" : "Nao");
        appendLine(html, "Impresso", diagnostico.impresso() ? "Sim" : "Nao");
        appendLine(html, "Tem linhas", diagnostico.temLinhas() ? "Sim" : "Nao");
        appendLine(html, "Pode anular", diagnostico.podeAnular() ? "Sim" : "Nao");
        appendLine(html, "Data/hora operacao", documento.dataHoraOperacao());
        appendLine(html, "Momento emissao", documento.momentoEmissao());
        html.append("</div></div>");
    }

    private void appendLinhas(StringBuilder html, List<LinhaDocumentoFinanceiroDto> linhas) {
        html.append("<h2>Linhas</h2><table><thead><tr>");
        html.append("<th>#</th><th>Pendente</th><th>Documento</th><th>Data</th><th>Vencimento</th>");
        html.append("<th>Valor doc.</th><th>Pendente antes</th><th>A liquidar</th><th>Desconto</th><th>Liquido</th><th>Novo pendente</th>");
        html.append("</tr></thead><tbody>");
        for (LinhaDocumentoFinanceiroDto linha : linhas) {
            html.append("<tr>");
            html.append("<td>").append(escape(linha.numeroLinha())).append("</td>");
            html.append("<td>").append(escape(linha.pendenteId())).append("</td>");
            html.append("<td>").append(escape(linha.tipoDocumentoId())).append(" ")
                    .append(escape(linha.serieDocumento())).append("/")
                    .append(escape(linha.numeroDocumento())).append("</td>");
            html.append("<td>").append(escape(linha.dataDocumento())).append("</td>");
            html.append("<td>").append(escape(linha.dataVencimento())).append("</td>");
            html.append("<td>").append(escape(format(linha.valorDocumento()))).append("</td>");
            html.append("<td>").append(escape(format(linha.valorPendenteAntes()))).append("</td>");
            html.append("<td>").append(escape(format(linha.valorALiquidar()))).append("</td>");
            html.append("<td>").append(escape(format(linha.descontoValor()))).append("</td>");
            html.append("<td>").append(escape(format(linha.valorPagamentoLiquido()))).append("</td>");
            html.append("<td>").append(escape(format(linha.novoValorPendente()))).append("</td>");
            html.append("</tr>");
        }
        html.append("</tbody></table>");
    }

    private void appendTotais(StringBuilder html, DocumentoFinanceiroDiagnosticoTotaisDto totais) {
        html.append("<h2>Totais</h2><table><thead><tr><th>Campo</th><th>Cabecalho</th><th>Linhas</th></tr></thead><tbody>");
        appendTotalRow(html, "Valor pagamento bruto", totais.cabecalhoValorPagamentoBruto(), totais.linhasValorALiquidar());
        appendTotalRow(html, "Valor desconto financeiro", totais.cabecalhoValorDescontoFinanceiro(), totais.linhasValorDesconto());
        appendTotalRow(html, "Valor pagamento liquido", totais.cabecalhoValorPagamentoLiquido(), totais.linhasValorPagamentoLiquido());
        html.append("</tbody></table>");
        html.append("<p>Coerencia dos totais: <span class=\"")
                .append(totais.coerente() ? "ok" : "erro")
                .append("\">")
                .append(totais.coerente() ? "OK" : "DIFERENCAS")
                .append("</span></p>");
    }

    private void appendMensagens(StringBuilder html, String titulo, List<String> mensagens) {
        html.append("<h2>").append(escape(titulo)).append("</h2>");
        if (mensagens.isEmpty()) {
            html.append("<p class=\"ok\">Sem ").append(escape(titulo.toLowerCase())).append(".</p>");
            return;
        }
        html.append("<ul>");
        for (String mensagem : mensagens) {
            html.append("<li>").append(escape(mensagem)).append("</li>");
        }
        html.append("</ul>");
    }

    private void appendLine(StringBuilder html, String label, Object value) {
        html.append("<p><span class=\"label\">")
                .append(escape(label))
                .append(":</span> ")
                .append(escape(value))
                .append("</p>");
    }

    private void appendTotalRow(StringBuilder html, String label, BigDecimal cabecalho, BigDecimal linhas) {
        html.append("<tr><td>")
                .append(escape(label))
                .append("</td><td>")
                .append(escape(format(cabecalho)))
                .append("</td><td>")
                .append(escape(format(linhas)))
                .append("</td></tr>");
    }

    private String format(BigDecimal value) {
        return value == null ? "" : value.setScale(6, RoundingMode.HALF_UP).toPlainString();
    }

    private String escape(Object value) {
        if (value == null) {
            return "";
        }
        return value.toString()
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
