package com.ar2lda.fac.financial;

import com.ar2lda.fac.exception.BadRequestException;
import com.ar2lda.fac.exception.ConflictException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Aplicação explícita do dinheiro já recebido; não emite outro recibo. */
@Service
public class RecebimentoPorContaLedger {
    private final JdbcTemplate db;
    public RecebimentoPorContaLedger(JdbcTemplate db) { this.db=db; }

    @Transactional
    public BigDecimal aplicar(UUID pedido, long recibo, long pendente, BigDecimal valor, String actor) {
        if (pedido == null || valor == null || actor == null || actor.isBlank()) throw new BadRequestException("Pedido incompleto");
        final BigDecimal montante;
        try { montante=valor.setScale(2,RoundingMode.UNNECESSARY); }
        catch (ArithmeticException e) { throw new BadRequestException("Valor exige cêntimos exactos"); }
        if (montante.signum()<=0) throw new BadRequestException("Valor deve ser positivo");
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))","RC_CONTA:"+pedido);
        var anteriores=db.queryForList("select documento_financeiro_id,pendente_id,valor,utilizador_codigo from recebimento_por_conta_aplicacao where id=?",pedido);
        if (!anteriores.isEmpty()) {
            var a=anteriores.getFirst();
            if (((Number)a.get("documento_financeiro_id")).longValue()!=recibo || ((Number)a.get("pendente_id")).longValue()!=pendente
                    || ((BigDecimal)a.get("valor")).compareTo(montante)!=0 || !actor.equals(a.get("utilizador_codigo")))
                throw new ConflictException("Identificador de aplicação já usado com outros dados");
            return montante;
        }
        var alvos=db.queryForList("select p.id_cliente,p.id_moeda,p.valor_pendente from pendente p join documento_comercial d on d.id=p.id_documento_comercial join tipodocumento t on t.id=d.id_tipo_documento where p.id=? and t.codigo_fiscal='FT' and d.estado='EMITIDO' and not d.anulado for update of p",pendente);
        var origens=db.queryForList("select d.id_cliente,d.id_moeda,c.valor from recebimento_por_conta c join documento_financeiro d on d.id=c.documento_financeiro_id where d.id=? and not d.anulado for update of c,d",recibo);
        if (alvos.size()!=1 || origens.size()!=1) throw new BadRequestException("Recibo ou pendente activo não encontrado");
        var a=alvos.getFirst();var o=origens.getFirst();
        BigDecimal consumido=db.queryForObject("select coalesce(sum(valor),0) from recebimento_por_conta_aplicacao where documento_financeiro_id=?",BigDecimal.class,recibo);
        if (!a.get("id_cliente").equals(o.get("id_cliente")) || !a.get("id_moeda").equals(o.get("id_moeda"))
                || montante.compareTo((BigDecimal)a.get("valor_pendente"))>0
                || montante.add(consumido).compareTo((BigDecimal)o.get("valor"))>0)
            throw new BadRequestException("Aplicação excede crédito ou pendente, ou pertence a outro cliente");
        db.update("insert into recebimento_por_conta_aplicacao(id,documento_financeiro_id,pendente_id,valor,utilizador_codigo) values (?,?,?,?,?)",pedido,recibo,pendente,montante,actor);
        return montante;
    }
}
