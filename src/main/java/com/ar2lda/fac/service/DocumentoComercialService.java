package com.ar2lda.fac.service;

import com.ar2lda.fac.controller.dto.DocumentoComercialCreateDto;
import com.ar2lda.fac.controller.dto.AnularDocumentoRequest;
import com.ar2lda.fac.controller.dto.DocumentoComercialDiagnosticoDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialDiagnosticoPendenteDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialDiagnosticoTotaisDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialEmitirDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialImpressaoDto;
import com.ar2lda.fac.controller.dto.DocumentoComercialUpdateDto;
import com.ar2lda.fac.controller.dto.EmitenteFiscalSnapshotDto;
import com.ar2lda.fac.controller.dto.LinhaDocumentoComercialDto;
import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.exception.ConflictException;
import com.ar2lda.fac.exception.NotFoundException;
import com.ar2lda.fac.mapper.DocumentoComercialMapper;
import com.ar2lda.fac.mapper.EmpresaMapper;
import com.ar2lda.fac.mapper.LinhaDocumentoComercialMapper;
import com.ar2lda.fac.model.Armazem;
import com.ar2lda.fac.model.Cliente;
import com.ar2lda.fac.model.DocumentoComercial;
import com.ar2lda.fac.model.Empresa;
import com.ar2lda.fac.model.EstadoDocumentoComercial;
import com.ar2lda.fac.model.LinhaDocumentoComercial;
import com.ar2lda.fac.model.MPagamento;
import com.ar2lda.fac.model.Moeda;
import com.ar2lda.fac.model.Morada;
import com.ar2lda.fac.model.PPagamento;
import com.ar2lda.fac.model.Pendente;
import com.ar2lda.fac.model.RIva;
import com.ar2lda.fac.model.Serie;
import com.ar2lda.fac.model.SerieId;
import com.ar2lda.fac.model.TipoDocumento;
import com.ar2lda.fac.model.TipoAuditoriaEvento;
import com.ar2lda.fac.model.TipoLinhaDocumento;
import com.ar2lda.fac.model.PermissaoFuncional;
import com.ar2lda.fac.model.ResultadoAuditoria;
import com.ar2lda.fac.model.Transporte;
import com.ar2lda.fac.model.Utilizador;
import com.ar2lda.fac.repository.ArmazemRepository;
import com.ar2lda.fac.repository.ClienteRepository;
import com.ar2lda.fac.repository.DocumentoComercialRepository;
import com.ar2lda.fac.repository.EmpresaRepository;
import com.ar2lda.fac.repository.LinhaDocumentoComercialRepository;
import com.ar2lda.fac.repository.LinhaDocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.MPagamentoRepository;
import com.ar2lda.fac.repository.MoedaRepository;
import com.ar2lda.fac.repository.MoradaRepository;
import com.ar2lda.fac.repository.PPagamentoRepository;
import com.ar2lda.fac.repository.PendenteRepository;
import com.ar2lda.fac.repository.RIvaRepository;
import com.ar2lda.fac.repository.SerieRepository;
import com.ar2lda.fac.repository.TipoDocumentoRepository;
import com.ar2lda.fac.repository.TransporteRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import com.ar2lda.fac.security.FunctionalAuthorization;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DocumentoComercialService {

    @org.springframework.beans.factory.annotation.Value("${fac.demo.saft.ft-only:false}")
    private boolean demoSaftFtOnly;

    @org.springframework.beans.factory.annotation.Value("${fac.demo.fr.enabled:false}")
    private boolean demoFrEnabled;

    @org.springframework.beans.factory.annotation.Value("${fac.demo.nc.enabled:false}")
    private boolean demoNcEnabled;

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);

    private final DocumentoComercialRepository documentoRepository;
    private final TipoDocumentoRepository tipoDocumentoRepository;
    private final TipoDocumentoService tipoDocumentoService;
    private final SerieRepository serieRepository;
    private final ClienteRepository clienteRepository;
    private final EmpresaRepository empresaRepository;
    private final MoradaRepository moradaRepository;
    private final ArmazemRepository armazemRepository;
    private final MoedaRepository moedaRepository;
    private final RIvaRepository rIvaRepository;
    private final MPagamentoRepository mPagamentoRepository;
    private final com.ar2lda.fac.fiscal.catalog.FiscalCatalog fiscalCatalog;
    private final PPagamentoRepository pPagamentoRepository;
    private final TransporteRepository transporteRepository;
    private final LinhaDocumentoComercialRepository linhaRepository;
    private final LinhaDocumentoFinanceiroRepository linhaDocumentoFinanceiroRepository;
    private final CurrentUserService currentUserService;
    private final PendenteRepository pendenteRepository;
    private final SerieService serieService;
    private final PendenteService pendenteService;
    private final AtcudService atcudService;
    private final FiscalQrService fiscalQrService;
    private final EmissionReadinessService emissionReadiness;
    private final LinhaDocumentoComercialService linhaDocumentoComercialService;
    private final DocumentoComercialMapper mapper;
    private final LinhaDocumentoComercialMapper linhaMapper;
    private final EmpresaMapper empresaMapper;
    private final AuditoriaService auditoriaService;
    private final AuditoriaIsoladaService auditoriaIsoladaService;
    private final FunctionalAuthorization authorization;
    private final Clock clock;
    private final com.ar2lda.fac.financial.FinancialFtOrigin financialFtOrigin;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final org.springframework.beans.factory.ObjectProvider<com.ar2lda.fac.demo.DemoNcReferenceVerifier> ncReferenceVerifier;
    private final org.springframework.beans.factory.ObjectProvider<com.ar2lda.fac.demo.DemoNcOriginVerifier> ncOriginVerifier;
    private final org.springframework.beans.factory.ObjectProvider<com.ar2lda.fac.financial.NotaCreditoLedger> ncLedger;

    @Transactional
    public DocumentoComercialDto create(DocumentoComercialCreateDto dto) {
        TipoDocumento tipoDocumento = findTipoDocumento(dto.tipoDocumentoId());
        validateSerie(dto.tipoDocumentoId(), dto.serie());
        Cliente cliente = findCliente(dto.clienteId());

        DocumentoComercial documento = new DocumentoComercial();
        documento.setTipoDocumento(tipoDocumento);
        documento.setSerie(dto.serie());
        documento.setEstado(EstadoDocumentoComercial.RASCUNHO);
        documento.setFiscalMotorVersion(MotorFiscalService.VERSION);
        documento.setDataEmissao(dto.dataEmissao());
        documento.setDataPrestacao(dto.dataPrestacao());
        documento.setCliente(cliente);

        applyEditableFields(documento, cliente, dto.moradaEnvioId(), dto.armazemCargaId(), dto.moedaId(),
                dto.rivaId(), dto.mPagamentoId(), dto.pPagamentoId(), dto.transporteId(), dto.dataCarga(),
                dto.horaCarga(), dto.matricula(), dto.dataDescarga(), dto.horaDescarga(), dto.peso(),
                dto.observacoes());
        snapshotCliente(documento, cliente);

        DocumentoComercial saved = documentoRepository.save(documento);
        auditoriaService.registar(TipoAuditoriaEvento.DOCUMENTO_CRIADO, "DOCUMENTO_COMERCIAL", saved.getId(),
                "Rascunho criado", "{\"versao\":1,\"estado\":\"RASCUNHO\"}");
        return mapper.toDTO(saved);
    }

    public Page<com.ar2lda.fac.controller.dto.DocumentoComercialResumoDto> list(
            String search, EstadoDocumentoComercial estado, LocalDate dataEmissao,
            String documento, String cliente, Pageable pageable) {
        String searchTerm = like(search);
        String documentoTerm = like(documento);
        String clienteTerm = like(cliente);
        return documentoRepository.findResumos(searchTerm, searchTerm.isEmpty(), estado,
                dataEmissao == null ? LocalDate.of(1900, 1, 1) : dataEmissao, dataEmissao == null,
                documentoTerm, documentoTerm.isEmpty(), clienteTerm, clienteTerm.isEmpty(), pageable);
    }

    private String like(String value) {
        return value == null || value.isBlank() ? "" : "%" + value.trim().toLowerCase() + "%";
    }

    public DocumentoComercialDto getById(Long id) {
        return mapper.toDTO(findDocumento(id));
    }

    public DocumentoComercialImpressaoDto getImpressao(Long id) {
        DocumentoComercial documento = findDocumento(id);
        return buildImpressao(documento);
    }

    private DocumentoComercialImpressaoDto buildImpressao(DocumentoComercial documento) {
        List<LinhaDocumentoComercialDto> linhas = linhaRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documento.getId())
                .stream()
                .map(linha -> linhaMapper.toDTO(linha, documento.getFiscalSnapshotVersion() != null))
                .toList();

        boolean ncDemoEmitida="NC".equals(documento.getTipoDocumento().getId())
                && documento.getEstado()!=EstadoDocumentoComercial.RASCUNHO
                && ("NC26".equals(documento.getSerie())
                    || com.ar2lda.fac.demo.DemoSignatureSource.isDemoPayload(documento.getQrPayload()));
        if (ncDemoEmitida) {
            var verifier=ncReferenceVerifier.getIfAvailable();
            if (verifier == null) throw new ConflictException("Verificador da referência assinada da NC indisponível");
            var referencias=verifier.verificarDocumento(documento.getId(),documento.getNumeroDocumentoCompleto());
            return new DocumentoComercialImpressaoDto(buildEmitenteImpressao(documento),mapper.toDTO(documento),
                    linhas,referencias.documento(),referencias.linhas());
        }

        return new DocumentoComercialImpressaoDto(
                buildEmitenteImpressao(documento),
                mapper.toDTO(documento),
                linhas,
                referenciaRectificacao(documento),
                referenciasLinhas(documento,linhas)
        );
    }

    private List<DocumentoComercialImpressaoDto.ReferenciaLinha> referenciasLinhas(
            DocumentoComercial nota, List<LinhaDocumentoComercialDto> linhas) {
        if (!"NC".equals(nota.getTipoDocumento().getId()) ||
                (!demoNcEnabled && !"NC26".equals(nota.getSerie())
                        && !com.ar2lda.fac.demo.DemoSignatureSource.isDemoPayload(nota.getQrPayload()))) return null;
        var referencias=jdbc.query("""
                select b.linha_nc_id,b.linha_origem_id,o.numero_linha from nc_linha_origem_rascunho b
                join nc_referencia r on r.documento_nc_id=b.documento_nc_id
                join linha_documento_comercial n on n.id=b.linha_nc_id and n.id_documento_comercial=b.documento_nc_id
                join linha_documento_comercial o on o.id=b.linha_origem_id and o.id_documento_comercial=r.documento_origem_id
                where b.documento_nc_id=? and n.tipo_linha='COMERCIAL' and o.tipo_linha='COMERCIAL' order by b.linha_nc_id
                """,
                (rs,n)->new DocumentoComercialImpressaoDto.ReferenciaLinha(rs.getLong(1),rs.getLong(2),rs.getInt(3)),nota.getId());
        if (nota.getEstado()==EstadoDocumentoComercial.RASCUNHO && referencias.isEmpty()) return null;
        var comerciais=linhas.stream().filter(l->l.tipoLinha()==com.ar2lda.fac.model.TipoLinhaDocumento.COMERCIAL)
                .map(LinhaDocumentoComercialDto::id).collect(java.util.stream.Collectors.toSet());
        if (comerciais.isEmpty() || referencias.size()!=comerciais.size()
                || !referencias.stream().map(DocumentoComercialImpressaoDto.ReferenciaLinha::linhaNotaId)
                        .collect(java.util.stream.Collectors.toSet()).equals(comerciais))
            throw new ConflictException("Cada linha comercial da NC exige uma linha histórica da factura");
        return referencias;
    }

    private DocumentoComercialImpressaoDto.ReferenciaRectificacao referenciaRectificacao(DocumentoComercial nota) {
        if (!"NC".equals(nota.getTipoDocumento().getId())) return null;
        boolean ncDemoEmitida=nota.getEstado()!=EstadoDocumentoComercial.RASCUNHO
                && ("NC26".equals(nota.getSerie())
                || com.ar2lda.fac.demo.DemoSignatureSource.isDemoPayload(nota.getQrPayload()));
        if (!demoNcEnabled && !ncDemoEmitida) return null;
        if (ncDemoEmitida) {
            var verifier=ncReferenceVerifier.getIfAvailable();
            if (verifier == null) throw new ConflictException("Verificador da referência assinada da NC indisponível");
            return verifier.verificar(nota.getId(),nota.getNumeroDocumentoCompleto());
        }
        var referencias = jdbc.query("""
                select r.documento_origem_id,r.numero_origem,r.data_origem,r.motivo,
                       d.id_tipo_documento,d.estado,d.anulado,d.id_cliente,d.id_moeda,
                       d.numero_documento_completo,d.data_emissao
                from nc_referencia r join documento_comercial d on d.id=r.documento_origem_id
                where r.documento_nc_id=?
                """, (rs,n) -> new Object[]{rs.getLong(1),rs.getString(2),rs.getObject(3,LocalDate.class),rs.getString(4),
                     rs.getString(5),rs.getString(6),rs.getBoolean(7),rs.getLong(8),rs.getString(9),rs.getString(10),
                     rs.getObject(11,LocalDate.class)}, nota.getId());
        if (nota.getEstado()==EstadoDocumentoComercial.RASCUNHO && referencias.isEmpty()) return null;
        if (referencias.size()!=1) throw new ConflictException("Nota de crédito sem referência histórica única");
        var r=referencias.getFirst();
        boolean mesmaIdentidade="FT".equals(r[4]) && r[1] instanceof String numero && !numero.isBlank()
                && r[2] != null && nota.getCliente().getId().equals(r[7])
                && nota.getMoeda().getId().equals(r[8]) && java.util.Objects.equals(r[1],r[9])
                && java.util.Objects.equals(r[2],r[10]) && r[3] instanceof String motivo && !motivo.isBlank();
        boolean origemActiva="EMITIDO".equals(r[5]) && Boolean.FALSE.equals(r[6]);
        if (!mesmaIdentidade || (nota.getEstado()==EstadoDocumentoComercial.RASCUNHO && !origemActiva))
            throw new ConflictException("Referência da nota de crédito não corresponde à factura de origem");
        return new DocumentoComercialImpressaoDto.ReferenciaRectificacao((Long)r[0],(String)r[1],(LocalDate)r[2],(String)r[3]);
    }


    private EmitenteFiscalSnapshotDto buildEmitenteImpressao(DocumentoComercial documento) {
        if (documento.getFiscalSnapshotVersion() != null) {
            return new EmitenteFiscalSnapshotDto(
                    documento.getEmitenteNome(), documento.getEmitenteNif(), documento.getEmitenteMorada(),
                    documento.getEmitenteMorada1(), documento.getEmitenteCodPostal(), documento.getEmitenteLocalidade(),
                    documento.getEmitentePais(), documento.getEmitenteEmail(), documento.getEmitenteWeb(),
                    documento.getEmitenteCapitalSocial(), documento.getEmitenteMatriculaRegisto(),
                    documento.getEmitenteCae(), documento.getEmitenteDescricaoCae(),
                    documento.getEmitenteNomeComercial(), documento.getEmitenteTelefone(), documento.getEmitenteIban(),
                    documento.getEmitenteBicSwift(), documento.getEmitenteObservacoesLegais(), documento.getEmitenteTextoRodape(),
                    documento.getEmitenteLogo(), documento.getEmitenteLogoMediaType()
            );
        }
        if (documento.getEstado() != EstadoDocumentoComercial.RASCUNHO) {
            return new EmitenteFiscalSnapshotDto(null, null, null, null, null, null, null, null, null,
                    null, null, null, null);
        }
        Empresa empresa = empresaRepository.findById(Empresa.EMPRESA_ID)
                .orElseThrow(() -> new NotFoundException("Empresa proprietaria nao encontrada"));
        return new EmitenteFiscalSnapshotDto(
                empresa.getNome(), empresa.getNif(), empresa.getMorada(), empresa.getMorada1(),
                empresa.getCodPostal().getId(), empresa.getLocalidade(), empresa.getPais().getId(),
                empresa.getEmail(), empresa.getWeb(), empresa.getCapitalSocial(),
                empresa.getMatriculaRegistoComercial(), empresa.getCae(), empresa.getDescricaoCae(),
                empresa.getNomeComercial(), empresa.getTelefone(), empresa.getIban(), empresa.getBicSwift(),
                empresa.getObservacoesLegais(), empresa.getTextoRodape(), empresa.getLogo(), empresa.getLogoMediaType()
        );
    }

    @Transactional
    public void marcarComoImpresso(Long id) {
        DocumentoComercial documento = findDocumento(id);
        documento.setImpresso(true);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public DocumentoComercialDiagnosticoDto getDiagnostico(Long id) {
        DocumentoComercial documento = findDocumento(id);
        List<LinhaDocumentoComercial> linhas = linhaRepository.findByDocumentoComercialIdOrderByNumeroLinha(id);
        Optional<Pendente> pendente = pendenteRepository.findByDocumentoComercialId(id);
        boolean temRecebimentosAtivos = linhaDocumentoFinanceiroRepository.existsActiveLinesForDocumentoComercial(id);

        List<String> alertas = new ArrayList<>();
        List<String> bloqueios = new ArrayList<>();

        if (linhas.isEmpty()) {
            bloqueios.add("Documento comercial nao tem linhas");
        }
        if (documento.getEstado() == EstadoDocumentoComercial.EMITIDO) {
            bloqueios.add("Documento comercial ja se encontra emitido");
        }
        if (documento.isAnulado()) {
            bloqueios.add("Documento comercial encontra-se anulado");
        }
        if (temRecebimentosAtivos) {
            bloqueios.add("Documento comercial tem recebimentos ativos. Anule primeiro os respetivos documentos financeiros");
        }
        if (documento.getEstado() == EstadoDocumentoComercial.EMITIDO && pendente.isEmpty()
                && !documento.getTipoDocumento().isLiquidacaoImediata() && !documento.isAnulado()) {
            alertas.add("Documento emitido sem pendente associado");
        }

        DocumentoComercialDiagnosticoTotaisDto totais = buildDiagnosticoTotais(documento, linhas);
        if (!totais.coerente()) {
            alertas.add("Totais do cabecalho nao coincidem com os totais calculados pelas linhas");
        }

        var avaliacao = emissionReadiness.evaluate(documento, linhas);
        boolean podeEmitir = avaliacao.elegivel();
        boolean podeAnular = documento.getEstado() == EstadoDocumentoComercial.EMITIDO
                && !documento.isAnulado()
                && !temRecebimentosAtivos
                && pendente.map(p -> p.getValorPendente().compareTo(p.getValorDocumento()) == 0).orElse(true);

        return new DocumentoComercialDiagnosticoDto(
                documento.getId(),
                buildReferencia(documento),
                documento.getEstado(),
                documento.isAnulado(),
                documento.isImpresso(),
                documento.isLiquidado(),
                !linhas.isEmpty(),
                podeEmitir,
                podeAnular,
                buildDiagnosticoPendente(pendente),
                totais,
                alertas,
                bloqueios,
                avaliacao
        );
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public String getDiagnosticoHtml(Long id) {
        DocumentoComercialImpressaoDto impressao = getImpressao(id);
        DocumentoComercialDiagnosticoDto diagnostico = getDiagnostico(id);

        StringBuilder html = new StringBuilder();
        html.append("""
                <!doctype html>
                <html lang="pt">
                <head>
                  <meta charset="utf-8">
                  <title>Relatorio de conferencia</title>
                  <style>
                    body { font-family: Arial, sans-serif; margin: 32px; color: #222; }
                    h1, h2 { margin-bottom: 8px; }
                    .aviso { padding: 12px; border: 1px solid #b45309; background: #fff7ed; margin-bottom: 24px; }
                    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-bottom: 24px; }
                    .card { border: 1px solid #ddd; padding: 12px; border-radius: 4px; }
                    table { border-collapse: collapse; width: 100%; margin-bottom: 24px; }
                    th, td { border: 1px solid #ddd; padding: 8px; text-align: left; }
                    th { background: #f3f4f6; }
                    .linha-texto td { background: #fff; }
                    .linha-texto-conteudo { line-height: 1.45; overflow-wrap: anywhere; }
                    .ok { color: #166534; font-weight: bold; }
                    .erro { color: #991b1b; font-weight: bold; }
                    .muted { color: #666; }
                  </style>
                </head>
                <body>
                """);
        html.append("<h1>Relatorio de conferencia do documento comercial</h1>");
        html.append("<div class=\"aviso\"><strong>Nao e documento fiscal.</strong> Este relatorio serve apenas para conferir dados, linhas, totais, alertas e bloqueios antes do reporting final.</div>");

        html.append("<div class=\"grid\">");
        appendEmpresa(html, impressao.empresa());
        appendDocumento(html, impressao.documento(), diagnostico);
        html.append("</div>");

        appendCliente(html, impressao.documento());
        appendLinhas(html, impressao.linhas());
        appendTotais(html, diagnostico.totais());
        appendPendente(html, diagnostico.pendente());
        appendMensagens(html, "Alertas", diagnostico.alertas());
        appendMensagens(html, "Impedimentos de emissão", diagnostico.avaliacaoEmissao().impedimentos().stream().map(m -> m.mensagem()).toList());
        appendMensagens(html, "Avisos de emissão", diagnostico.avaliacaoEmissao().avisos().stream().map(m -> m.mensagem()).toList());
        appendLine(html, "Total projectado", diagnostico.avaliacaoEmissao().totalProjectado());
        appendMensagens(html, "Bloqueios", diagnostico.bloqueios());

        html.append("""
                </body>
                </html>
                """);
        return html.toString();
    }

    @Transactional
    public DocumentoComercialDto recalcularFiscal(Long id) {
        DocumentoComercial documento = findDocumentoForUpdate(id);
        validateRascunho(documento);
        linhaDocumentoComercialService.recalcularTotais(documento);
        return mapper.toDTO(documento);
    }

    @Transactional
    public DocumentoComercialDto update(Long id, DocumentoComercialUpdateDto dto) {
        DocumentoComercial documento = findDocumentoForUpdate(id);
        validateRascunho(documento);
        documento.setDataEmissao(dto.dataEmissao());
        documento.setDataPrestacao(dto.dataPrestacao());
        applyEditableFields(documento, documento.getCliente(), dto.moradaEnvioId(), dto.armazemCargaId(), dto.moedaId(),
                dto.rivaId(), dto.mPagamentoId(), dto.pPagamentoId(), dto.transporteId(), dto.dataCarga(),
                dto.horaCarga(), dto.matricula(), dto.dataDescarga(), dto.horaDescarga(), dto.peso(),
                dto.observacoes());
        linhaDocumentoComercialService.recalcularTotais(documento);
        DocumentoComercial saved = documentoRepository.save(documento);
        auditoriaService.registar(TipoAuditoriaEvento.DOCUMENTO_ALTERADO, "DOCUMENTO_COMERCIAL", id,
                "Rascunho alterado", "{\"versao\":1}");
        return mapper.toDTO(saved);
    }

    @Transactional
    public void delete(Long id) {
        DocumentoComercial documento = findDocumentoForUpdate(id);
        validateRascunho(documento);
        linhaRepository.deleteByDocumentoComercialId(id);
        documentoRepository.delete(documento);
        auditoriaService.registar(TipoAuditoriaEvento.DOCUMENTO_ELIMINADO_RASCUNHO, "DOCUMENTO_COMERCIAL", id,
                "Rascunho eliminado", "{\"versao\":1}");
    }

    @Transactional
    public DocumentoComercialDto emitir(Long id, DocumentoComercialEmitirDto dto) { return emit(id,dto,false); }

    /** Internal FR act only; not exposed by a controller. SQL requires complete V30 act at commit. */
    @Transactional(Transactional.TxType.MANDATORY)
    public DocumentoComercialDto emitirFrProjectado(Long id, DocumentoComercialEmitirDto dto) { return emit(id,dto,true); }

    private DocumentoComercialDto emit(Long id, DocumentoComercialEmitirDto dto,boolean immediateAct) {
        Long ncOrigem=null;
        if (demoNcEnabled && demoSaftFtOnly && !immediateAct) {
            var referencias=jdbc.query("""
                    select r.documento_origem_id,r.numero_origem from nc_referencia r
                    join documento_comercial n on n.id=r.documento_nc_id
                    where n.id=? and n.id_tipo_documento='NC' and n.serie='NC26'
                    """,(rs,n)->new Object[]{rs.getLong(1),rs.getString(2)},id);
            if (!referencias.isEmpty()) {
                if (referencias.size()!=1) throw new ConflictException("Referência histórica da NC não é única");
                var referencia=referencias.getFirst();
                ncOrigem=(Long)referencia[0];
                var bloqueios=jdbc.queryForList("select id from pendente where id_documento_comercial=? for update",ncOrigem);
                if (bloqueios.size()!=1) throw new ConflictException("Factura de origem sem pendente único");
                var verifier=ncOriginVerifier.getIfAvailable();
                if (verifier==null || ncLedger.getIfAvailable()==null || ncReferenceVerifier.getIfAvailable()==null)
                    throw new ConflictException("Circuito de NC demo não está disponível");
                verifier.verificar(ncOrigem,(String)referencia[1]);
            }
        }
        DocumentoComercial documento = findDocumentoForUpdate(id);
        boolean demoDeferredFt="DEMO26".equals(documento.getSerie()) && "FT".equals(documento.getTipoDocumento().getId())
                && !documento.getTipoDocumento().isLiquidacaoImediata() && !immediateAct;
        boolean demoImmediateFr=demoFrEnabled && "FR26".equals(documento.getSerie()) && "FRE".equals(documento.getTipoDocumento().getId())
                && documento.getTipoDocumento().isLiquidacaoImediata() && immediateAct;
        boolean demoNc=ncOrigem!=null && demoNcEnabled && "NC26".equals(documento.getSerie())
                && "NC".equals(documento.getTipoDocumento().getId()) && !immediateAct;
        if (demoSaftFtOnly && !(demoDeferredFt || demoImmediateFr || demoNc))
            throw new BadRequestException("Candidata SAF-T demo: apenas facturas FT/DEMO26 diferidas estão habilitadas");
        validateRascunho(documento);
        documento.setTipoDocumento(tipoDocumentoService.lockConfiguration(documento.getTipoDocumento().getId()));
        var projection=fiscalCatalog.frForType(documento.getTipoDocumento().getId());
        if(projection.isPresent()!=immediateAct)throw new ConflictException("Projected FR requires its explicit governed quittance act");
        if(immediateAct) {
            var revision=projection.orElseThrow();
            documento.consolidateFrProjection(revision.key().revision(),revision.definition().path("semantics").path("documentLabel").asText());
        }
        validateNaoAnulado(documento);
        validateTemLinhas(documento);
        validateDataEmissao(documento);
        if (!"EUR".equals(documento.getMoeda().getId()))
            throw new BadRequestException("Emissão fiscal não EUR exige conversão normativa ainda não habilitada");

        linhaDocumentoComercialService.recalcularTotais(documento);
        if (documento.isFiscalRecalculoAviso() && !Boolean.TRUE.equals(dto.recalculoConfirmado()))
            throw new BadRequestException("O recálculo alterou o rascunho; confirme os valores antes da emissão");
        validateTotaisCoerentes(documento);

        snapshotCliente(documento, documento.getCliente());
        Empresa empresa = empresaRepository.findById(Empresa.EMPRESA_ID)
                .orElseThrow(() -> new NotFoundException("Empresa proprietaria nao encontrada"));

        Utilizador emissor = currentUserService.resolve(dto.emissorId(), "emitir documento comercial");
        SerieNumeracao numeracao = serieService.proximoNumeroParaEmissao(
                documento.getTipoDocumento().getId(),
                documento.getSerie()
        );
        documento.setNumeroDocumento(numeracao.numeroSequencial());
        documento.atribuirNumeroDocumentoCompleto(buildNumeroDocumentoCompleto(documento));
        documento.atribuirAtcud(
                numeracao.codigoValidacaoAt(),
                atcudService.gerar(numeracao.codigoValidacaoAt(), numeracao.numeroSequencial())
        );
        Serie serieUtilizada = serieRepository.findById(new SerieId(
                        documento.getTipoDocumento().getId(), documento.getSerie()))
                .orElseThrow(() -> new NotFoundException("Série não encontrada para consolidar o snapshot fiscal"));
        linhaDocumentoComercialService.consolidarSnapshotsFiscais(documento);
        documento.consolidarSnapshotFiscal(empresa, serieUtilizada);
        atribuirQrFiscal(documento);
        documento.setEstado(EstadoDocumentoComercial.EMITIDO);
        documento.setMomentoEmissao(OffsetDateTime.now());
        documento.setEmissor(emissor);

        DocumentoComercial saved = demoNc ? documentoRepository.saveAndFlush(documento) : documentoRepository.save(documento);
        if (demoNc) {
            var referencia=ncReferenceVerifier.getObject().verificarDocumento(saved.getId(),saved.getNumeroDocumentoCompleto());
            if (!ncOrigem.equals(referencia.documento().documentoId()))
                throw new ConflictException("Factura assinada da NC não corresponde à origem validada");
            ncLedger.getObject().registarCredito(saved.getId(),ncOrigem);
        } else {
            pendenteService.criarDeDocumento(saved);
            financialFtOrigin.originateNewEmission(saved, emissor);
        }
        auditoriaService.registarComo(TipoAuditoriaEvento.DOCUMENTO_EMITIDO, "DOCUMENTO_COMERCIAL", saved.getId(),
                emissor, ResultadoAuditoria.SUCESSO, saved.getNumeroDocumentoCompleto(), "Documento emitido",
                "{\"versao\":1,\"estadoAnterior\":\"RASCUNHO\",\"estadoNovo\":\"EMITIDO\",\"numero\":"
                        + saved.getNumeroDocumento() + "}");
        return mapper.toDTO(saved);
    }

    @Transactional
    public DocumentoComercialDto anular(Long id, AnularDocumentoRequest request) {
        // Keep debt identity ahead of documentary/financial locks; cancellation rules are unchanged.
        var lockedPending = pendenteRepository.findByDocumentoComercialIdForUpdate(id);
        DocumentoComercial documento = findDocumentoForUpdate(id);
        Utilizador utilizador = currentUserService.resolve(
                documento.getEmissor() == null ? null : documento.getEmissor().getCodigo(),
                "anular documento comercial");
        String motivo = request.motivo() == null ? "" : request.motivo().trim();
        try {
            authorization.require(PermissaoFuncional.DOCUMENTO_ANULAR);
            validatePodeAnular(documento);
            if ("FR".equals(documento.getProjectionExternalType())) {
                throw new ConflictException("A FR exige o circuito próprio de anulação");
            }

            if (motivo.length() < 5 || motivo.length() > 500) {
                throw new BadRequestException("Motivo da anulacao deve ter entre 5 e 500 caracteres");
            }
            if (linhaDocumentoFinanceiroRepository.existsActiveLinesForDocumentoComercial(documento.getId())) {
                throw new ConflictException("O documento nao pode ser anulado porque possui movimentos financeiros associados");
            }
            lockedPending.ifPresent(pendente -> {
                if (pendente.getValorPendente().compareTo(pendente.getValorDocumento()) != 0) {
                    throw new ConflictException("O documento nao pode ser anulado porque possui movimentos financeiros associados");
                }
                pendente.setValorPendente(BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP));
                pendenteRepository.save(pendente);
            });
        } catch (org.springframework.security.access.AccessDeniedException | ConflictException | BadRequestException exception) {
            auditoriaIsoladaService.registar(TipoAuditoriaEvento.TENTATIVA_ANULACAO_NEGADA, "DOCUMENTO_COMERCIAL", id,
                    utilizador, ResultadoAuditoria.FALHA, documento.getNumeroDocumentoCompleto(),
                    exception.getMessage(), "{\"versao\":1,\"estado\":\"" + documento.getEstado() + "\"}");
            throw exception;
        }
        financialFtOrigin.reverseLinkedOrigin(documento, utilizador, motivo);
        documento.anular(motivo, utilizador, OffsetDateTime.now(clock));
        DocumentoComercial saved = documentoRepository.save(documento);
        auditoriaService.registarComo(TipoAuditoriaEvento.DOCUMENTO_ANULADO, "DOCUMENTO_COMERCIAL", saved.getId(),
                utilizador, ResultadoAuditoria.SUCESSO, saved.getNumeroDocumentoCompleto(), "Documento anulado",
                "{\"versao\":1,\"tipoDocumento\":\"" + jsonEscape(saved.getTipoDocumento().getId())
                        + "\",\"estadoAnterior\":\"EMITIDO\",\"estadoNovo\":\"ANULADO\",\"motivo\":\""
                        + jsonEscape(motivo) + "\"}");
        return mapper.toDTO(saved);
    }

    private void applyEditableFields(DocumentoComercial documento, Cliente cliente, Long moradaEnvioId, String armazemCargaId,
                                     String moedaId, String rivaId, String mPagamentoId, String pPagamentoId,
                                     String transporteId, java.time.LocalDate dataCarga, java.time.LocalTime horaCarga,
                                     String matricula, java.time.LocalDate dataDescarga, java.time.LocalTime horaDescarga,
                                     java.math.BigDecimal peso, String observacoes) {
        Morada moradaEnvio = findMoradaEnvio(moradaEnvioId, cliente);
        Armazem armazemCarga = findArmazem(armazemCargaId);

        documento.setMoradaEnvio(moradaEnvio);
        documento.setArmazemCarga(armazemCarga);
        documento.setMoeda(findMoedaOrDefault(moedaId, cliente.getMoeda()));
        documento.setRiva(findRIvaOrDefault(rivaId, cliente.getRiva()));
        documento.setMPagamento(findMPagamentoOrDefault(mPagamentoId, cliente.getMPagamento()));
        PPagamento pPagamento = findPPagamentoOrDefault(pPagamentoId, cliente.getPPagamento());
        documento.setPPagamento(pPagamento);
        documento.setDataVencimento(documento.getDataEmissao().plusDays(pPagamento.getDias()));
        documento.setTransporte(findTransporteOrDefault(transporteId, cliente.getTransporte()));
        documento.setDataCarga(dataCarga != null ? dataCarga : documento.getDataEmissao());
        documento.setHoraCarga(horaCarga);
        documento.setMatricula(matricula);
        documento.setDataDescarga(dataDescarga);
        documento.setHoraDescarga(horaDescarga);
        documento.setPeso(peso);
        documento.setObservacoes(observacoes);

        snapshotEnvioEDescarga(documento, cliente, moradaEnvio);
        snapshotCarga(documento, armazemCarga);
    }

    private void snapshotCliente(DocumentoComercial documento, Cliente cliente) {
        documento.setClienteNome(cliente.getNome());
        documento.setClienteNif(cliente.getNif());
        documento.setClienteMorada(cliente.getMorada());
        documento.setClienteMorada1(cliente.getMorada1());
        documento.setClienteCodPostal(cliente.getCodPostal() == null ? null : cliente.getCodPostal().getId());
        documento.setClienteLocalidade(cliente.getLocalidade());
        documento.setClientePais(cliente.getPais().getId());
    }

    private void snapshotEnvioEDescarga(DocumentoComercial documento, Cliente cliente, Morada moradaEnvio) {
        if (moradaEnvio == null) {
            documento.setEnvioNome(null);
            documento.setEnvioMorada(null);
            documento.setEnvioMorada1(null);
            documento.setEnvioCodPostal(null);
            documento.setEnvioLocalidade(null);
            documento.setEnvioPais(null);
            documento.setDescargaMorada(cliente.getMorada());
            documento.setDescargaMorada1(cliente.getMorada1());
            documento.setDescargaCodPostal(cliente.getCodPostal() == null ? null : cliente.getCodPostal().getId());
            documento.setDescargaLocalidade(cliente.getLocalidade());
            documento.setDescargaPais(cliente.getPais().getId());
            return;
        }
        documento.setEnvioNome(moradaEnvio.getNome());
        documento.setEnvioMorada(moradaEnvio.getMorada());
        documento.setEnvioMorada1(moradaEnvio.getMorada1());
        documento.setEnvioCodPostal(moradaEnvio.getCodPostal().getId());
        documento.setEnvioLocalidade(moradaEnvio.getLocalidade());
        documento.setEnvioPais(cliente.getPais().getId());
        documento.setDescargaMorada(moradaEnvio.getMorada());
        documento.setDescargaMorada1(moradaEnvio.getMorada1());
        documento.setDescargaCodPostal(moradaEnvio.getCodPostal().getId());
        documento.setDescargaLocalidade(moradaEnvio.getLocalidade());
        documento.setDescargaPais(cliente.getPais().getId());
    }

    private void snapshotCarga(DocumentoComercial documento, Armazem armazem) {
        documento.setCargaNome(armazem.getNome());
        documento.setCargaMorada(armazem.getMorada());
        documento.setCargaMorada1(armazem.getMorada1());
        documento.setCargaCodPostal(armazem.getCodPostal().getId());
        documento.setCargaLocalidade(armazem.getLocalidade());
        documento.setCargaPais(armazem.getPais().getId());
    }

    private DocumentoComercial findDocumento(Long id) {
        return documentoRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Documento comercial não encontrado: " + id));
    }

    private DocumentoComercial findDocumentoForUpdate(Long id) {
        return documentoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Documento comercial não encontrado: " + id));
    }

    private TipoDocumento findTipoDocumento(String id) {
        return tipoDocumentoRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tipo de documento não encontrado: " + id));
    }

    private void validateSerie(String tipoDocumentoId, String serie) {
        if (!serieRepository.existsById(new SerieId(tipoDocumentoId, serie))) {
            throw new NotFoundException("Série não encontrada: " + tipoDocumentoId + "/" + serie);
        }
    }

    private Cliente findCliente(Long id) {
        return clienteRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Cliente não encontrado: " + id));
    }

    private Morada findMoradaEnvio(Long id, Cliente cliente) {
        if (id == null) {
            return null;
        }
        Morada morada = moradaRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Morada de envio não encontrada: " + id));
        if (!morada.getCliente().getId().equals(cliente.getId())) {
            throw new BadRequestException("Morada de envio não pertence ao cliente do documento");
        }
        return morada;
    }

    private Armazem findArmazem(String id) {
        return armazemRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Armazém de carga não encontrado: " + id));
    }

    private Moeda findMoedaOrDefault(String id, Moeda defaultValue) {
        if (id == null || id.isBlank()) {
            return defaultValue;
        }
        return moedaRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Moeda não encontrada: " + id));
    }

    private RIva findRIvaOrDefault(String id, RIva defaultValue) {
        if (id == null || id.isBlank()) {
            return defaultValue;
        }
        return rIvaRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Regime de IVA não encontrado: " + id));
    }

    private MPagamento findMPagamentoOrDefault(String id, MPagamento defaultValue) {
        if (id == null || id.isBlank()) {
            return defaultValue;
        }
        return mPagamentoRepository.findById(id.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Modo de pagamento não encontrado: " + id));
    }

    private PPagamento findPPagamentoOrDefault(String id, PPagamento defaultValue) {
        if (id == null || id.isBlank()) {
            if (defaultValue == null) {
                throw new BadRequestException("Prazo de pagamento é obrigatório no documento");
            }
            return defaultValue;
        }
        return pPagamentoRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Prazo de pagamento não encontrado: " + id));
    }

    private Transporte findTransporteOrDefault(String id, Transporte defaultValue) {
        if (id == null || id.isBlank()) {
            return defaultValue;
        }
        return transporteRepository.findById(id.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Transporte não encontrado: " + id));
    }

    private void validateRascunho(DocumentoComercial documento) {
        if (documento.getEstado() != EstadoDocumentoComercial.RASCUNHO) {
            throw new ConflictException("Documento comercial já foi emitido ou está num estado incompatível");
        }
    }
    private void validateTemLinhas(DocumentoComercial documento) {
        if (!linhaRepository.existsByDocumentoComercialIdAndTipoLinha(documento.getId(), TipoLinhaDocumento.COMERCIAL)) {
            throw new BadRequestException("Documento comercial deve ter pelo menos uma linha comercial para ser emitido");
        }
    }

    private void validateDataEmissao(DocumentoComercial documento) {
        LocalDate ultimaData = documentoRepository.findUltimaDataEmissao(
                documento.getTipoDocumento().getId(),
                documento.getSerie()
        );
        if (ultimaData != null && documento.getDataEmissao().isBefore(ultimaData)) {
            throw new BadRequestException("Data de emissao nao pode ser anterior ao ultimo documento emitido da serie");
        }
    }

    private void atribuirQrFiscal(DocumentoComercial documento) {
        DocumentoComercialImpressaoDto impressao = buildImpressao(documento);
        FiscalQrService.QrFiscal qr = fiscalQrService.buildDocumentoComercial(impressao);
        documento.atribuirQrFiscal(qr.payload(), qr.version());
    }

    private void validateTotaisCoerentes(DocumentoComercial documento) {
        List<LinhaDocumentoComercial> linhas = linhaRepository
                .findByDocumentoComercialIdOrderByNumeroLinha(documento.getId());
        if (!buildDiagnosticoTotais(documento, linhas).coerente()) {
            throw new BadRequestException("Totais do documento não coincidem com as linhas após recálculo");
        }
    }

    private String buildNumeroDocumentoCompleto(DocumentoComercial documento) {
        return documento.getTipoDocumento().getId() + " " + documento.getSerie() + "/" + documento.getNumeroDocumento();
    }

    private DocumentoComercialDiagnosticoPendenteDto buildDiagnosticoPendente(Optional<Pendente> pendente) {
        return pendente
                .map(p -> new DocumentoComercialDiagnosticoPendenteDto(
                        true,
                        p.getId(),
                        scale6(p.getValorDocumento()),
                        scale6(p.getValorPendente())
                ))
                .orElseGet(() -> new DocumentoComercialDiagnosticoPendenteDto(false, null, ZERO, ZERO));
    }

    private DocumentoComercialDiagnosticoTotaisDto buildDiagnosticoTotais(
            DocumentoComercial documento,
            List<LinhaDocumentoComercial> linhas
    ) {
        BigDecimal linhasValorBruto = ZERO;
        BigDecimal linhasValorDesconto = ZERO;
        BigDecimal linhasValorLinha = ZERO;
        BigDecimal linhasValorIvaTotal = ZERO;
        BigDecimal linhasValorTotal = ZERO;

        for (LinhaDocumentoComercial linha : linhas) {
            if (linha.getTipoLinha() == TipoLinhaDocumento.TEXTO) {
                continue;
            }
            BigDecimal valorLinha = scale6(linha.getValorLinha());
            BigDecimal valorIva = linha.getIvaLiquidado() != null ? linha.getIvaLiquidado() : valorLinha
                    .multiply(linha.getPercentagemIva())
                    .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);

            linhasValorBruto = linhasValorBruto.add(scale6(linha.getValorBruto()));
            linhasValorDesconto = linhasValorDesconto.add(scale6(linha.getValorDesconto()));
            linhasValorLinha = linhasValorLinha.add(valorLinha);
            linhasValorIvaTotal = linhasValorIvaTotal.add(valorIva);
            linhasValorTotal = linhasValorTotal.add(valorLinha).add(valorIva);
        }

        BigDecimal cabecalhoValorLinha = scale6(documento.getValorBruto()).subtract(scale6(documento.getValorDesconto()));
        boolean coerente = same(documento.getValorBruto(), linhasValorBruto)
                && same(documento.getValorDesconto(), linhasValorDesconto)
                && same(cabecalhoValorLinha, linhasValorLinha)
                && same(documento.getValorIvaTotal(), linhasValorIvaTotal)
                && same(documento.getValorTotal(), linhasValorTotal);

        return new DocumentoComercialDiagnosticoTotaisDto(
                scale6(documento.getValorBruto()),
                scale6(linhasValorBruto),
                scale6(documento.getValorDesconto()),
                scale6(linhasValorDesconto),
                scale6(cabecalhoValorLinha),
                scale6(linhasValorLinha),
                scale6(documento.getValorIvaTotal()),
                scale6(linhasValorIvaTotal),
                scale6(documento.getValorTotal()),
                scale6(linhasValorTotal),
                coerente
        );
    }

    private String buildReferencia(DocumentoComercial documento) {
        if (documento.getNumeroDocumentoCompleto() != null && !documento.getNumeroDocumentoCompleto().isBlank()) {
            return documento.getNumeroDocumentoCompleto();
        }
        if (documento.getNumeroDocumento() == null) {
            return documento.getTipoDocumento().getId() + " " + documento.getSerie() + "/RASCUNHO-" + documento.getId();
        }
        return documento.getTipoDocumento().getId() + " " + documento.getSerie() + "/" + documento.getNumeroDocumento();
    }

    private boolean same(BigDecimal left, BigDecimal right) {
        return scale6(left).compareTo(scale6(right)) == 0;
    }

    private BigDecimal scale6(BigDecimal value) {
        if (value == null) {
            return ZERO;
        }
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private void appendEmpresa(StringBuilder html, EmitenteFiscalSnapshotDto empresa) {
        html.append("<section class=\"card\"><h2>Empresa</h2>");
        appendLine(html, "Nome", empresa.nome());
        appendLine(html, "NIF", empresa.nif());
        appendLine(html, "Morada", empresa.morada());
        appendLine(html, "Codigo postal", empresa.codPostal());
        appendLine(html, "Localidade", empresa.localidade());
        appendLine(html, "Pais", empresa.pais());
        appendLine(html, "Email", empresa.email());
        html.append("</section>");
    }

    private void appendDocumento(StringBuilder html, DocumentoComercialDto documento, DocumentoComercialDiagnosticoDto diagnostico) {
        html.append("<section class=\"card\"><h2>Documento</h2>");
        appendLine(html, "Referencia", diagnostico.referencia());
        appendLine(html, "Estado", documento.estado());
        appendLine(html, "Data emissao", documento.dataEmissao());
        appendLine(html, "Data vencimento", documento.dataVencimento());
        appendLine(html, "Moeda", documento.moedaId());
        appendLine(html, "Regime IVA", documento.rivaId());
        appendLine(html, "Emissor", documento.emissorId());
        appendLine(html, "Pode emitir", diagnostico.podeEmitir() ? "Sim" : "Nao");
        appendLine(html, "Pode anular", diagnostico.podeAnular() ? "Sim" : "Nao");
        html.append("</section>");
    }

    private void appendCliente(StringBuilder html, DocumentoComercialDto documento) {
        html.append("<section class=\"card\"><h2>Cliente</h2>");
        appendLine(html, "Nome", documento.clienteNome());
        appendLine(html, "NIF", documento.clienteNif());
        appendLine(html, "Morada", documento.clienteMorada());
        appendLine(html, "Codigo postal", documento.clienteCodPostal());
        appendLine(html, "Localidade", documento.clienteLocalidade());
        appendLine(html, "Pais", documento.clientePais());
        html.append("</section>");
    }

    private void appendLinhas(StringBuilder html, List<LinhaDocumentoComercialDto> linhas) {
        html.append("<h2>Linhas</h2>");
        html.append("<table><thead><tr>");
        html.append("<th>#</th><th>Artigo</th><th>Descricao</th><th>Qtd.</th><th>Preco</th><th>Valor linha</th><th>IVA</th>");
        html.append("</tr></thead><tbody>");
        for (LinhaDocumentoComercialDto linha : linhas) {
            if (linha.tipoLinha() == TipoLinhaDocumento.TEXTO) {
                html.append("<tr class=\"linha-texto\">");
                html.append("<td>").append(escape(linha.numeroLinha())).append("</td>");
                html.append("<td colspan=\"6\" class=\"linha-texto-conteudo\">")
                        .append(escape(linha.descricao()).replace("\n", "<br>"))
                        .append("</td>");
            } else {
                html.append("<tr>");
                html.append("<td>").append(escape(linha.numeroLinha())).append("</td>");
                html.append("<td>").append(escape(linha.artigoId())).append("</td>");
                html.append("<td>").append(escape(linha.descricao())).append("</td>");
                html.append("<td>").append(format(linha.quantidade())).append("</td>");
                html.append("<td>").append(format(linha.precoUnitario())).append("</td>");
                html.append("<td>").append(format(linha.valorLinha())).append("</td>");
                html.append("<td>").append(escape(linha.tipoTaxaIvaId())).append(" ").append(format(linha.percentagemIva())).append("%</td>");
            }
            html.append("</tr>");
        }
        html.append("</tbody></table>");
    }

    private void appendTotais(StringBuilder html, DocumentoComercialDiagnosticoTotaisDto totais) {
        html.append("<h2>Totais</h2>");
        html.append("<table><thead><tr><th>Campo</th><th>Cabecalho</th><th>Linhas calculadas</th></tr></thead><tbody>");
        appendTotalRow(html, "Valor bruto", totais.cabecalhoValorBruto(), totais.linhasValorBruto());
        appendTotalRow(html, "Valor desconto", totais.cabecalhoValorDesconto(), totais.linhasValorDesconto());
        appendTotalRow(html, "Valor linha", totais.cabecalhoValorLinha(), totais.linhasValorLinha());
        appendTotalRow(html, "IVA total", totais.cabecalhoValorIvaTotal(), totais.linhasValorIvaTotal());
        appendTotalRow(html, "Total documento", totais.cabecalhoValorTotal(), totais.linhasValorTotal());
        html.append("</tbody></table>");
        html.append("<p>Coerencia dos totais: <span class=\"")
                .append(totais.coerente() ? "ok" : "erro")
                .append("\">")
                .append(totais.coerente() ? "OK" : "Com diferencas")
                .append("</span></p>");
    }

    private void appendPendente(StringBuilder html, DocumentoComercialDiagnosticoPendenteDto pendente) {
        html.append("<section class=\"card\"><h2>Pendente</h2>");
        appendLine(html, "Existe", pendente.existe() ? "Sim" : "Nao");
        appendLine(html, "ID", pendente.id());
        appendLine(html, "Valor documento", format(pendente.valorDocumento()));
        appendLine(html, "Valor pendente", format(pendente.valorPendente()));
        html.append("</section>");
    }

    private void appendMensagens(StringBuilder html, String titulo, List<String> mensagens) {
        html.append("<section class=\"card\"><h2>").append(escape(titulo)).append("</h2>");
        if (mensagens.isEmpty()) {
            html.append("<p class=\"muted\">Sem ").append(escape(titulo.toLowerCase())).append(".</p>");
        } else {
            html.append("<ul>");
            for (String mensagem : mensagens) {
                html.append("<li>").append(escape(mensagem)).append("</li>");
            }
            html.append("</ul>");
        }
        html.append("</section>");
    }

    private void appendLine(StringBuilder html, String label, Object value) {
        html.append("<p><strong>")
                .append(escape(label))
                .append(":</strong> ")
                .append(escape(value))
                .append("</p>");
    }

    private void appendTotalRow(StringBuilder html, String label, BigDecimal cabecalho, BigDecimal linhas) {
        html.append("<tr><td>")
                .append(escape(label))
                .append("</td><td>")
                .append(format(cabecalho))
                .append("</td><td>")
                .append(format(linhas))
                .append("</td></tr>");
    }

    private String format(BigDecimal value) {
        return scale6(value).toPlainString();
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

    private void validateNaoAnulado(DocumentoComercial documento) {
        if (documento.isAnulado()) {
            throw new BadRequestException("Documento comercial anulado nao pode ser alterado");
        }
    }

    private void validatePodeAnular(DocumentoComercial documento) {
        if (documento.getEstado() != EstadoDocumentoComercial.EMITIDO) {
            throw new ConflictException(documento.getEstado() == EstadoDocumentoComercial.ANULADO
                    ? "Documento comercial ja se encontra anulado"
                    : "Apenas documentos emitidos podem ser anulados");
        }
    }

    private String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "\\r").replace("\n", "\\n");
    }
}
