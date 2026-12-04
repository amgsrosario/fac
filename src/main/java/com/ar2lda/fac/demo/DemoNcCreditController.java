package com.ar2lda.fac.demo;

import com.ar2lda.fac.exception.ConflictException;
import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.financial.NotaCreditoLedger;
import com.ar2lda.fac.service.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.bind.annotation.*;

/** Consulta e aplicação expressa de crédito sintético, sem movimento de caixa. */
@RestController
@Profile("demo")
@ConditionalOnProperty(name="fac.demo.nc.enabled",havingValue="true")
@RequestMapping("/demo-nc")
@PreAuthorize("@functionalAuthorization.has(T(com.ar2lda.fac.model.PermissaoFuncional).TESOURARIA_GERIR)")
public class DemoNcCreditController {
    private final JdbcTemplate db; private final Environment environment; private final NotaCreditoLedger ledger;
    private final DemoNcReferenceVerifier verifier; private final CurrentUserService users;
    public DemoNcCreditController(JdbcTemplate db,Environment environment,NotaCreditoLedger ledger,DemoNcReferenceVerifier verifier,CurrentUserService users) {
        this.db=db;this.environment=environment;this.ledger=ledger;this.verifier=verifier;this.users=users;
    }
    public record Pendente(long id,String documento,BigDecimal saldo) {}
    public record Aplicacao(UUID id,String documento,BigDecimal valor,String utilizador,OffsetDateTime data) {}
    public record Credito(BigDecimal disponivel,List<Pendente> pendentes,List<Aplicacao> historico) {}
    public record Pedido(@NotNull UUID id,@NotNull Long pendenteId,@NotNull @DecimalMin("0.01") BigDecimal valor) {}
    public record Resultado(String estado,String motivo) {}

    @GetMapping("/{id}/credito")
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Credito credito(@PathVariable long id) {
        validarNota(id);
        var rows=db.queryForList("""
                select c.cliente_id,c.moeda_id,c.valor
                  - coalesce((select sum(valor) from nc_aplicacao_origem where documento_nc_id=c.documento_nc_id),0)
                  - coalesce((select sum(valor) from nc_compensacao where documento_nc_id=c.documento_nc_id),0) as disponivel
                from nc_credito c where c.documento_nc_id=?
                """,id);
        if(rows.size()!=1) throw new ConflictException("Crédito da nota indisponível");
        var row=rows.getFirst();
        var pendentes=db.query("""
                select p.id,d.numero_documento_completo,p.valor_pendente from pendente p
                join documento_comercial d on d.id=p.id_documento_comercial
                where p.id_cliente=? and p.id_moeda=? and p.valor_pendente>0 and d.id_tipo_documento='FT'
                  and d.estado='EMITIDO' and not d.anulado order by d.data_emissao,d.id
                """,(rs,n)->new Pendente(rs.getLong(1),rs.getString(2),rs.getBigDecimal(3)),row.get("cliente_id"),row.get("moeda_id"));
        var historico=db.query("""
                select c.id,d.numero_documento_completo,c.valor,c.utilizador_codigo,c.criado_em
                from nc_compensacao c join pendente p on p.id=c.pendente_id
                join documento_comercial d on d.id=p.id_documento_comercial
                where c.documento_nc_id=? order by c.criado_em,c.id
                """,(rs,n)->new Aplicacao(rs.getObject(1,UUID.class),rs.getString(2),rs.getBigDecimal(3),rs.getString(4),rs.getObject(5,OffsetDateTime.class)),id);
        return new Credito((BigDecimal)row.get("disponivel"),pendentes,historico);
    }
    @PostMapping("/{id}/compensacoes")
    @Transactional
    public Resultado compensar(@PathVariable long id,@Valid @RequestBody Pedido pedido) {
        DemoSignatureSource.validateIdentity(environment,db); DemoSignatureSource.validateSeries(db,environment);
        var actor=users.resolve(null,"aplicar crédito");
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))", "NC_COMPENSACAO:" + pedido.id());
        var anteriores=db.queryForList("select documento_nc_id,pendente_id,valor,utilizador_codigo from nc_compensacao where id=?",pedido.id());
        if (!anteriores.isEmpty()) {
            var a=anteriores.getFirst();
            if (((Number)a.get("documento_nc_id")).longValue()!=id || ((Number)a.get("pendente_id")).longValue()!=pedido.pendenteId()
                    || ((BigDecimal)a.get("valor")).compareTo(pedido.valor())!=0 || !actor.getCodigo().equals(a.get("utilizador_codigo")))
                return new Resultado("RECUSADO","Identificador de pedido já usado com outros dados");
            return new Resultado("CONFIRMADO",null);
        }
        var recusas=db.queryForList("select documento_nc_id,pendente_id,valor,utilizador_codigo,motivo from nc_compensacao_recusa where id=?",pedido.id());
        if (!recusas.isEmpty()) {
            var r=recusas.getFirst();
            if (((Number)r.get("documento_nc_id")).longValue()!=id || ((Number)r.get("pendente_id")).longValue()!=pedido.pendenteId()
                    || ((BigDecimal)r.get("valor")).compareTo(pedido.valor())!=0 || !actor.getCodigo().equals(r.get("utilizador_codigo")))
                return new Resultado("RECUSADO","Identificador de pedido já usado com outros dados");
            return new Resultado("RECUSADO",(String)r.get("motivo"));
        }
        try { validarNota(id); ledger.compensar(pedido.id(),id,pedido.pendenteId(),pedido.valor(),actor.getCodigo()); }
        catch (BadRequestException | ConflictException ex) {
            db.update("insert into nc_compensacao_recusa(id,documento_nc_id,pendente_id,valor,utilizador_codigo,motivo) values (?,?,?,?,?,?)",
                    pedido.id(),id,pedido.pendenteId(),pedido.valor(),actor.getCodigo(),ex.getMessage());
            return new Resultado("RECUSADO",ex.getMessage());
        }
        return new Resultado("CONFIRMADO",null);
    }
    private void validarNota(long id) {
        DemoSignatureSource.validateIdentity(environment,db); DemoSignatureSource.validateSeries(db,environment);
        var docs=db.queryForList("select numero_documento_completo from documento_comercial where id=? and id_tipo_documento='NC' and serie='NC26' and estado='EMITIDO' and not anulado",String.class,id);
        if(docs.size()!=1) throw new ConflictException("Nota de crédito activa indisponível");
        verifier.verificarDocumento(id,docs.getFirst());
    }
}
