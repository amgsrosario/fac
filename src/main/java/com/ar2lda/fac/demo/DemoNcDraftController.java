package com.ar2lda.fac.demo;

import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.exception.ConflictException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.HashSet;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Vincula um rascunho sintético às linhas de uma FT, sem emitir documentos. */
@RestController
@Profile("demo")
@ConditionalOnProperty(name="fac.demo.nc.enabled",havingValue="true")
@RequestMapping("/demo-nc")
@PreAuthorize("@functionalAuthorization.has(T(com.ar2lda.fac.model.PermissaoFuncional).DOCUMENTO_EDITAR_RASCUNHO)")
public class DemoNcDraftController {
    private final JdbcTemplate db;
    private final Environment environment;
    public DemoNcDraftController(JdbcTemplate db,Environment environment) { this.db=db; this.environment=environment; }
    public record Linha(@NotNull Long linhaNotaId,@NotNull Long linhaOrigemId) {}
    public record Pedido(@NotNull Long facturaId,@NotBlank @Size(max=50) String motivo,@NotEmpty List<@NotNull @Valid Linha> linhas) {}
    public record Factura(long id,String numero,java.time.LocalDate data,java.math.BigDecimal total) {}

    @GetMapping("/facturas")
    public List<Factura> facturas(@RequestParam long clienteId) {
        DemoSignatureSource.validateIdentity(environment,db);
        return db.query("""
                select d.id,d.numero_documento_completo,d.data_emissao,d.valor_total
                  from documento_comercial d join pendente p on p.id_documento_comercial=d.id
                 where d.id_cliente=? and d.id_tipo_documento='FT' and d.id_moeda='EUR'
                   and d.estado='EMITIDO' and not d.anulado
                 order by d.data_emissao desc,d.id desc limit 100
                """,(rs,n)->new Factura(rs.getLong(1),rs.getString(2),rs.getObject(3,java.time.LocalDate.class),rs.getBigDecimal(4)),clienteId);
    }

    @PutMapping("/{id}/origem")
    @Transactional
    public void origem(@PathVariable long id,@Valid @RequestBody Pedido pedido) {
        DemoSignatureSource.validateIdentity(environment,db);
        DemoSignatureSource.validateSeries(db,environment);
        if(pedido.linhas().stream().map(Linha::linhaNotaId).anyMatch(java.util.Objects::isNull)
                || pedido.linhas().stream().map(Linha::linhaOrigemId).anyMatch(java.util.Objects::isNull)
                || new HashSet<>(pedido.linhas().stream().map(Linha::linhaNotaId).toList()).size()!=pedido.linhas().size())
            throw new BadRequestException("Cada linha da nota deve ter uma origem única");
        var pending=db.queryForList("select id from pendente where id_documento_comercial=? for update",pedido.facturaId());
        if(pending.size()!=1) throw new ConflictException("Factura sem pendente único");
        var facturas=db.queryForList("select numero_documento_completo,data_emissao from documento_comercial where id=? and id_tipo_documento='FT' and estado='EMITIDO' and not anulado for update",pedido.facturaId());
        if(facturas.size()!=1) throw new ConflictException("Factura de origem indisponível");
        var notas=db.queryForList("select id from documento_comercial where id=? and id_tipo_documento='NC' and serie='NC26' and estado='RASCUNHO' for update",id);
        if(notas.size()!=1) throw new ConflictException("Rascunho NC indisponível");
        long count=db.queryForObject("select count(*) from linha_documento_comercial where id_documento_comercial=? and tipo_linha='COMERCIAL'",Long.class,id);
        if(count!=pedido.linhas().size()) throw new BadRequestException("Indica a origem de todas as linhas comerciais");
        for(var linha:pedido.linhas()) {
            Boolean valido=db.queryForObject("""
                    select exists(select 1 from linha_documento_comercial n,linha_documento_comercial o
                      where n.id=? and n.id_documento_comercial=? and n.tipo_linha='COMERCIAL'
                        and o.id=? and o.id_documento_comercial=? and o.tipo_linha='COMERCIAL')
                    """,Boolean.class,linha.linhaNotaId(),id,linha.linhaOrigemId(),pedido.facturaId());
            if(!Boolean.TRUE.equals(valido)) throw new BadRequestException("Linha da factura ou da nota inválida");
        }
        var existentes=db.queryForList("select documento_origem_id from nc_referencia where documento_nc_id=?",Long.class,id);
        if(!existentes.isEmpty() && !existentes.getFirst().equals(pedido.facturaId()))
            throw new ConflictException("A factura de origem do rascunho não pode ser substituída");
        db.update("delete from nc_linha_origem_rascunho where documento_nc_id=?",id);
        if(existentes.isEmpty()) db.update("insert into nc_referencia(documento_nc_id,documento_origem_id,numero_origem,data_origem,motivo) values (?,?,?,?,?)",
                id,pedido.facturaId(),facturas.getFirst().get("numero_documento_completo"),facturas.getFirst().get("data_emissao"),pedido.motivo().trim());
        else db.update("update nc_referencia set motivo=? where documento_nc_id=?",pedido.motivo().trim(),id);
        for(var linha:pedido.linhas()) db.update("insert into nc_linha_origem_rascunho(documento_nc_id,linha_nc_id,linha_origem_id) values (?,?,?)",id,linha.linhaNotaId(),linha.linhaOrigemId());
    }
}
