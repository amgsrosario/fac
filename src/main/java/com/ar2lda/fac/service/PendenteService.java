package com.ar2lda.fac.service;

import com.ar2lda.fac.controller.dto.ContaCorrenteClienteDiagnosticoDto;
import com.ar2lda.fac.controller.dto.ContaCorrentePendentePageDto;
import com.ar2lda.fac.controller.dto.ContaCorrentePendenteResumoMoedaDto;
import com.ar2lda.fac.controller.dto.ContaCorrenteDocumentoDto;
import com.ar2lda.fac.controller.dto.ContaCorrenteMoedaResumoDto;
import com.ar2lda.fac.controller.dto.ContaCorrenteMovimentoDto;
import com.ar2lda.fac.controller.dto.PendenteDto;
import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.exception.NotFoundException;
import com.ar2lda.fac.mapper.PendenteMapper;
import com.ar2lda.fac.model.Cliente;
import com.ar2lda.fac.model.DocumentoComercial;
import com.ar2lda.fac.model.EstadoDocumentoComercial;
import com.ar2lda.fac.model.LinhaDocumentoFinanceiro;
import com.ar2lda.fac.model.Pendente;
import com.ar2lda.fac.repository.ClienteRepository;
import com.ar2lda.fac.repository.LinhaDocumentoFinanceiroRepository;
import com.ar2lda.fac.repository.PendenteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PendenteService {

    private final PendenteRepository repository;
    private final LinhaDocumentoFinanceiroRepository linhaDocumentoFinanceiroRepository;
    private final ClienteRepository clienteRepository;
    private final Clock clock;
    private final PendenteMapper mapper;
    private final org.springframework.jdbc.core.JdbcTemplate db;

    public Page<PendenteDto> list(Pageable pageable) {
        return repository.findAll(pageable).map(mapper::toDTO);
    }

    public PendenteDto getById(Long id) {
        return mapper.toDTO(repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Pendente nao encontrado: " + id)));
    }

    @Transactional(readOnly = true)
    public ContaCorrentePendentePageDto contaCorrente(Long clienteId, String search, String vencimento,
                                                      boolean excluirLiquidados, Pageable pageable) {
        String normalizedSearch = search == null ? "" : search.trim().toLowerCase();
        String normalizedVencimento = switch (vencimento == null ? "all" : vencimento) {
            case "overdue", "not-overdue" -> vencimento;
            default -> "all";
        };
        LocalDate hoje = LocalDate.now(clock);
        int size = pageable.getPageSize() == 50 ? 50 : 20;
        Pageable normalizedPageable = PageRequest.of(
                Math.max(0, pageable.getPageNumber()),
                size,
                Sort.by(Sort.Order.desc("dataDocumento"), Sort.Order.desc("id"))
        );
        boolean searchEmpty = normalizedSearch.isEmpty();
        boolean searchLiquidado = !searchEmpty && "liquidado".contains(normalizedSearch);
        boolean searchVencido = !searchEmpty && "vencido".contains(normalizedSearch);
        boolean searchParcial = !searchEmpty && "parcial".contains(normalizedSearch);
        boolean searchAberto = !searchEmpty && "aberto".contains(normalizedSearch);
        Page<PendenteDto> page = repository.findContaCorrente(
                clienteId, normalizedSearch, searchEmpty, searchLiquidado, searchVencido,
                searchParcial, searchAberto, normalizedVencimento, excluirLiquidados, hoje, normalizedPageable
        );
        List<ContaCorrentePendenteResumoMoedaDto> totais = repository.summarizeContaCorrente(
                clienteId, normalizedSearch, searchEmpty, searchLiquidado, searchVencido,
                searchParcial, searchAberto, normalizedVencimento, excluirLiquidados, hoje
        );
        return new ContaCorrentePendentePageDto(
                page.getContent(), page.getTotalElements(), page.getTotalPages(),
                page.getNumber(), page.getSize(), totais
        );
    }

    @Transactional(readOnly = true)
    public List<PendenteDto> listAbertosPorCliente(Long clienteId, String moedaId) {
        String normalizedMoedaId = moedaId == null || moedaId.isBlank() ? null : moedaId.trim().toUpperCase();
        return repository.findAbertosPorCliente(clienteId, normalizedMoedaId).stream()
                .map(mapper::toDTO)
                .toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ContaCorrenteClienteDiagnosticoDto diagnosticoContaCorrenteCliente(Long clienteId) {
        Cliente cliente = clienteRepository.findById(clienteId)
                .orElseThrow(() -> new NotFoundException("Cliente nao encontrado: " + clienteId));
        List<Pendente> pendentes = repository.findByClienteIdOrderByDataDocumentoAscNumeroDocumentoAsc(clienteId);
        Map<Long, List<LinhaDocumentoFinanceiro>> movimentosPorPendente = movimentosPorPendente(pendentes);
        List<ContaCorrenteDocumentoDto> documentos = pendentes.stream()
                .map(pendente -> buildDocumento(pendente, movimentosPorPendente.getOrDefault(pendente.getId(), List.of())))
                .toList();

        return new ContaCorrenteClienteDiagnosticoDto(
                cliente.getId(),
                cliente.getNome(),
                buildTotais(clienteId, documentos),
                documentos,
                buildAlertas(documentos)
        );
    }

    public Pendente criarDeDocumento(DocumentoComercial documento) {
        if (documento.getTipoDocumento().isLiquidacaoImediata()) {
            return null;
        }
        if (documento.getEstado() != EstadoDocumentoComercial.EMITIDO || documento.getNumeroDocumento() == null) {
            throw new BadRequestException("Pendente so pode ser criado para documento emitido");
        }
        return repository.findByDocumentoComercialId(documento.getId())
                .orElseGet(() -> repository.save(novoPendente(documento)));
    }

    private Pendente novoPendente(DocumentoComercial documento) {
        BigDecimal valorTotal = documento.getValorTotal();
        if (valorTotal == null || valorTotal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Documento sem valor nao gera pendente");
        }

        Pendente pendente = new Pendente();
        pendente.setDocumentoComercial(documento);
        pendente.setCliente(documento.getCliente());
        pendente.setTipoDocumento(documento.getTipoDocumento());
        pendente.setNumeroDocumento(documento.getNumeroDocumento());
        pendente.setSerieDocumento(documento.getSerie());
        pendente.setValorDocumento(valorTotal);
        pendente.setValorPendente(valorTotal);
        pendente.setDataDocumento(documento.getDataEmissao());
        pendente.setDataVencimento(documento.getDataVencimento());
        pendente.setMoeda(documento.getMoeda());
        return pendente;
    }

    private Map<Long, List<LinhaDocumentoFinanceiro>> movimentosPorPendente(List<Pendente> pendentes) {
        List<Long> ids = pendentes.stream().map(Pendente::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<LinhaDocumentoFinanceiro>> result = new LinkedHashMap<>();
        linhaDocumentoFinanceiroRepository
                .findByPendenteIdInOrderByDocumentoFinanceiroDataEmissaoAscDocumentoFinanceiroNumeroDocumentoAscNumeroLinhaAsc(ids)
                .forEach(linha -> result.computeIfAbsent(linha.getPendente().getId(), key -> new ArrayList<>()).add(linha));
        return result;
    }

    private ContaCorrenteDocumentoDto buildDocumento(Pendente pendente, List<LinhaDocumentoFinanceiro> movimentos) {
        BigDecimal recebidoAtivo = movimentos.stream()
                .filter(linha -> !linha.getDocumentoFinanceiro().isAnulado())
                .map(LinhaDocumentoFinanceiro::getValorPagamentoLiquido)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal recebidoAnulado = movimentos.stream()
                .filter(linha -> linha.getDocumentoFinanceiro().isAnulado())
                .map(LinhaDocumentoFinanceiro::getValorPagamentoLiquido)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var aplicacoes = db.query("""
                select f.id,f.id_tipo_documento,f.serie,f.numero_documento,f.data_emissao,f.anulado,
                       a.valor,a.novo_valor_pendente,a.criado_em from recebimento_por_conta_aplicacao a
                join documento_financeiro f on f.id=a.documento_financeiro_id
                where a.pendente_id=? order by a.criado_em,a.id
                """, (rs,n) -> new ContaCorrenteMovimentoDto(rs.getLong(1),rs.getString(2),rs.getString(3),
                rs.getLong(4),rs.getObject(5,LocalDate.class),rs.getBoolean(6),rs.getBigDecimal(7),
                BigDecimal.ZERO,rs.getBigDecimal(7),rs.getBigDecimal(8),rs.getObject(9,java.time.OffsetDateTime.class)), pendente.getId());
        recebidoAtivo = recebidoAtivo.add(aplicacoes.stream().filter(m -> !m.anulado())
                .map(ContaCorrenteMovimentoDto::valorLiquido).reduce(BigDecimal.ZERO,BigDecimal::add));
        var historico = new ArrayList<>(movimentos.stream().map(this::buildMovimento).toList());
        historico.addAll(aplicacoes);

        return new ContaCorrenteDocumentoDto(
                pendente.getId(),
                pendente.getDocumentoComercial().getId(),
                pendente.getTipoDocumento().getId(),
                pendente.getSerieDocumento(),
                pendente.getNumeroDocumento(),
                pendente.getDataDocumento(),
                pendente.getDataVencimento(),
                estadoPendente(pendente),
                pendente.getMoeda().getId(),
                pendente.getValorDocumento(),
                recebidoAtivo,
                recebidoAnulado,
                pendente.getValorPendente(),
                historico
        );
    }

    private ContaCorrenteMovimentoDto buildMovimento(LinhaDocumentoFinanceiro linha) {
        return new ContaCorrenteMovimentoDto(
                linha.getDocumentoFinanceiro().getId(),
                linha.getDocumentoFinanceiro().getTipoDocumento().getId(),
                linha.getDocumentoFinanceiro().getSerie(),
                linha.getDocumentoFinanceiro().getNumeroDocumento(),
                linha.getDocumentoFinanceiro().getDataEmissao(),
                linha.getDocumentoFinanceiro().isAnulado(),
                linha.getValorALiquidar(),
                linha.getDescontoValor(),
                linha.getValorPagamentoLiquido(),
                linha.getNovoValorPendente()
        );
    }

    private String estadoPendente(Pendente pendente) {
        if (pendente.getDocumentoComercial().isAnulado()) {
            return "ANULADO";
        }
        if (pendente.getValorPendente().compareTo(BigDecimal.ZERO) <= 0) {
            return "LIQUIDADO";
        }
        if (pendente.getDataVencimento().isBefore(LocalDate.now())) {
            return "VENCIDO";
        }
        if (pendente.getValorPendente().compareTo(pendente.getValorDocumento()) < 0) {
            return "PARCIAL";
        }
        return "ABERTO";
    }

    private List<ContaCorrenteMoedaResumoDto> buildTotais(Long clienteId, List<ContaCorrenteDocumentoDto> documentos) {
        Map<String, List<ContaCorrenteDocumentoDto>> porMoeda = new LinkedHashMap<>();
        documentos.forEach(documento -> porMoeda.computeIfAbsent(documento.moedaId(), key -> new ArrayList<>()).add(documento));

        Map<String, BigDecimal> creditos = new LinkedHashMap<>();
        db.query("""
                select c.moeda_id, sum(c.valor
                    - coalesce((select sum(valor) from nc_aplicacao_origem where documento_nc_id=c.documento_nc_id),0)
                    - coalesce((select sum(valor) from nc_compensacao where documento_nc_id=c.documento_nc_id),0))
                  from nc_credito c join documento_comercial n on n.id=c.documento_nc_id
                 where c.cliente_id=? and n.estado='EMITIDO' and not n.anulado group by c.moeda_id
                """, rs -> { creditos.put(rs.getString(1), rs.getBigDecimal(2)); }, clienteId);
        db.query("""
                select f.id_moeda, sum(c.valor - coalesce((select sum(a.valor) from recebimento_por_conta_aplicacao a
                    where a.documento_financeiro_id=c.documento_financeiro_id),0))
                from recebimento_por_conta c join documento_financeiro f on f.id=c.documento_financeiro_id
                where f.id_cliente=? and not f.anulado group by f.id_moeda
                """, rs -> { creditos.merge(rs.getString(1),rs.getBigDecimal(2),BigDecimal::add); }, clienteId);
        creditos.keySet().forEach(moeda -> porMoeda.computeIfAbsent(moeda, key -> new ArrayList<>()));
        return porMoeda.entrySet().stream()
                .map(entry -> buildTotalMoeda(entry.getKey(), entry.getValue(), creditos.getOrDefault(entry.getKey(), BigDecimal.ZERO)))
                .sorted(Comparator.comparing(ContaCorrenteMoedaResumoDto::moedaId))
                .toList();
    }

    private ContaCorrenteMoedaResumoDto buildTotalMoeda(String moedaId, List<ContaCorrenteDocumentoDto> documentos, BigDecimal credito) {
        return new ContaCorrenteMoedaResumoDto(
                moedaId,
                documentos.size(),
                documentos.stream().filter(documento -> "VENCIDO".equals(documento.estado())).count(),
                sum(documentos.stream().map(ContaCorrenteDocumentoDto::valorDocumento).toList()),
                sum(documentos.stream().map(ContaCorrenteDocumentoDto::valorRecebidoAtivo).toList()),
                sum(documentos.stream().map(ContaCorrenteDocumentoDto::valorRecebidoAnulado).toList()),
                sum(documentos.stream().map(ContaCorrenteDocumentoDto::valorPendente).toList()),
                credito,
                sum(documentos.stream().map(ContaCorrenteDocumentoDto::valorPendente).toList()).subtract(credito)
        );
    }

    private BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<String> buildAlertas(List<ContaCorrenteDocumentoDto> documentos) {
        List<String> alertas = new ArrayList<>();
        long moedas = documentos.stream().map(ContaCorrenteDocumentoDto::moedaId).distinct().count();
        if (moedas > 1) {
            alertas.add("Cliente tem movimentos em mais do que uma moeda; totais devem ser lidos por moeda.");
        }
        long vencidos = documentos.stream().filter(documento -> "VENCIDO".equals(documento.estado())).count();
        if (vencidos > 0) {
            alertas.add("Cliente tem documentos vencidos.");
        }
        return alertas;
    }
}
