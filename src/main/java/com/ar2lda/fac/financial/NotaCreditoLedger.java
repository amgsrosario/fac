package com.ar2lda.fac.financial;

import com.ar2lda.fac.exception.BadRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Bloco interno, ainda sem ligação à emissão ou à interface. */
@Service
@Profile("demo")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="fac.demo.nc.enabled",havingValue="true")
public class NotaCreditoLedger {
    private final JdbcTemplate db;

    public NotaCreditoLedger(JdbcTemplate db) { this.db = db; }

    /** Chamar apenas depois de verificar ambas as provas assinadas, na transacção de emissão. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registarCredito(long notaId, long origemId) {
        var pendentes=db.query("select id,id_cliente,id_moeda,valor_pendente from pendente where id_documento_comercial=? for update",
                (rs,n)->new PendenteOrigem(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getBigDecimal(4)),origemId);
        require(pendentes.size()==1,"Factura de origem sem pendente único");
        var pendente=pendentes.getFirst();
        var nota=documentoBloqueado(notaId);
        require("NC".equals(nota.tipo()) && nota.emitido() && nota.cliente()==pendente.cliente()
                && "EUR".equals(nota.moeda()) && nota.moeda().equals(pendente.moeda()),"NC ou factura de origem incompatível");
        BigDecimal total=euros(nota.total());
        require(total.signum()>0,"NC sem valor positivo");
        var provas=db.queryForList("""
                select o.id,o.quantidade,o.base_tributavel,o.valor_imposto,o.percentagem_iva,
                       o.tipo_taxa_iva_codigo,o.fiscal_tratamento_liquidacao,o.fiscal_misencao_codigo,o.fiscal_fundamento,
                       n.quantidade as nota_quantidade,n.base_tributavel as nota_base,n.valor_imposto as nota_iva,
                       coalesce((select sum(x.quantidade) from nc_rectificacao_linha x where x.linha_origem_id=o.id),0) as quantidade_anterior,
                       coalesce((select sum(x.base) from nc_rectificacao_linha x where x.linha_origem_id=o.id),0) as base_anterior,
                       coalesce((select sum(x.iva) from nc_rectificacao_linha x where x.linha_origem_id=o.id),0) as iva_anterior
                  from nc_linha_origem_rascunho b join linha_documento_comercial o on o.id=b.linha_origem_id
                  join linha_documento_comercial n on n.id=b.linha_nc_id
                 where b.documento_nc_id=? order by o.id for update of o
                """,notaId);
        require(!provas.isEmpty(),"NC sem linhas de origem comprovadas");
        for(var linha:provas) {
            var original=new com.ar2lda.fac.fiscal.creditnote.LimitesRectificacao.Valores(
                    (BigDecimal)linha.get("quantidade"),(BigDecimal)linha.get("base_tributavel"),(BigDecimal)linha.get("valor_imposto"));
            var anteriores=new com.ar2lda.fac.fiscal.creditnote.LimitesRectificacao.Valores(
                    (BigDecimal)linha.get("quantidade_anterior"),(BigDecimal)linha.get("base_anterior"),(BigDecimal)linha.get("iva_anterior"));
            var proposta=new com.ar2lda.fac.fiscal.creditnote.LimitesRectificacao.Valores(
                    (BigDecimal)linha.get("nota_quantidade"),(BigDecimal)linha.get("nota_base"),(BigDecimal)linha.get("nota_iva"));
            try {
                com.ar2lda.fac.fiscal.creditnote.RectificacaoHistoricaSegura.validar(original,anteriores,proposta,
                        (BigDecimal)linha.get("percentagem_iva"),(String)linha.get("tipo_taxa_iva_codigo"),
                        (String)linha.get("fiscal_tratamento_liquidacao"),(String)linha.get("fiscal_misencao_codigo"),
                        (String)linha.get("fiscal_fundamento"),false);
            } catch (IllegalArgumentException | NullPointerException erro) {
                throw new BadRequestException("Rectificação histórica não comprovada na linha " + linha.get("id") + ": " + erro.getMessage());
            }
        }
        int credito=db.update("""
                insert into nc_credito(documento_nc_id,documento_origem_id,cliente_id,moeda_id,valor)
                select d.id,r.documento_origem_id,d.id_cliente,d.id_moeda,d.valor_total
                  from documento_comercial d join nc_referencia r on r.documento_nc_id=d.id
                 where d.id=? and r.documento_origem_id=?
                """,notaId,origemId);
        require(credito==1,"Referência de origem não comprovada");
        int linhas=db.update("""
                insert into nc_rectificacao_linha(documento_nc_id,linha_nc_id,linha_origem_id,quantidade,base,iva)
                select b.documento_nc_id,b.linha_nc_id,b.linha_origem_id,n.quantidade,n.base_tributavel,n.valor_imposto
                  from nc_linha_origem_rascunho b join linha_documento_comercial n on n.id=b.linha_nc_id
                 where b.documento_nc_id=? order by b.linha_nc_id
                """,notaId);
        require(linhas>0,"NC sem linhas de origem comprovadas");
        BigDecimal antes=euros(pendente.valor());
        BigDecimal aplicado=total.min(antes);
        if(aplicado.signum()>0) db.update("insert into nc_aplicacao_origem(documento_nc_id,pendente_id,valor,valor_antes,valor_depois) values (?,?,?,?,?)",
                notaId,pendente.id(),aplicado,antes,antes.subtract(aplicado));
    }

    /** Operação expressa sem criação de documento financeiro ou movimento de caixa. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public BigDecimal compensar(UUID pedido, long notaId, long pendenteId, BigDecimal montante, String utilizador) {
        require(pedido != null && utilizador != null && !utilizador.isBlank(), "Pedido e utilizador obrigatórios");
        BigDecimal valor = euros(montante);
        require(valor.signum() > 0, "Compensação deve ser positiva");
        require(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from utilizador where codigo=? and not inativo)",
                Boolean.class, utilizador)), "Utilizador inexistente ou inactivo");
        // Serialise request identities, including conflicting requests for different credits.
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))", "NC_COMPENSACAO:" + pedido);
        var anterior = db.query("select documento_nc_id,pendente_id,valor,utilizador_codigo from nc_compensacao where id=?",
                (rs,n) -> new Pedido(rs.getLong(1),rs.getLong(2),rs.getBigDecimal(3),rs.getString(4)), pedido);
        if (!anterior.isEmpty()) {
            Pedido p = anterior.getFirst();
            require(p.nota() == notaId && p.pendente() == pendenteId && p.valor().compareTo(valor) == 0
                    && p.utilizador().equals(utilizador), "Identificador de pedido já usado com outros dados");
            return p.valor();
        }
        // Pending first, matching the legacy receipt and cancellation lock order.
        var pendentes = db.query("select id_cliente,id_moeda,valor_pendente from pendente where id=? for update",
                (rs,n) -> new Credito(rs.getLong(1),rs.getString(2),rs.getBigDecimal(3)), pendenteId);
        require(pendentes.size() == 1, "Pendente inexistente");
        Credito pendente = pendentes.getFirst();
        var creditos = db.query("select cliente_id,moeda_id,valor from nc_credito where documento_nc_id=? for update",
                (rs,n) -> new Credito(rs.getLong(1),rs.getString(2),rs.getBigDecimal(3)), notaId);
        require(creditos.size() == 1, "Crédito inexistente");
        Credito credito = creditos.getFirst();
        var nota = documentoBloqueado(notaId);
        require("NC".equals(nota.tipo()) && nota.emitido(), "A nota de crédito não está activa");
        var facturas = db.query("select d.estado,d.anulado from pendente p join documento_comercial d on d.id=p.id_documento_comercial where p.id=? for update of d",
                (rs,n) -> "EMITIDO".equals(rs.getString(1)) && !rs.getBoolean(2), pendenteId);
        require(facturas.size() == 1 && facturas.getFirst(), "O documento do pendente não está activo");
        require(credito.cliente() == pendente.cliente() && credito.moeda().equals(pendente.moeda()),
                "O crédito e a dívida devem pertencer ao mesmo cliente e moeda");
        BigDecimal utilizado = db.queryForObject("""
                select coalesce((select sum(valor) from nc_compensacao where documento_nc_id=?),0)
                     + coalesce((select sum(valor) from nc_aplicacao_origem where documento_nc_id=?),0)
                """, BigDecimal.class, notaId, notaId);
        NotaCreditoAllocation.Compensacao resultado;
        try { resultado = NotaCreditoAllocation.compensar(credito.valor().subtract(utilizado), pendente.valor(), valor); }
        catch (IllegalArgumentException erro) { throw new BadRequestException(erro.getMessage()); }
        db.update("insert into nc_compensacao(id,documento_nc_id,pendente_id,valor,utilizador_codigo) values (?,?,?,?,?)",
                pedido, notaId, pendenteId, valor, utilizador);
        return resultado.aplicado();
    }

    private Documento documentoBloqueado(long id) {
        var docs = db.query("select id_tipo_documento,estado,anulado,id_cliente,id_moeda,valor_total from documento_comercial where id=? for update",
                (rs,n) -> new Documento(rs.getString(1), "EMITIDO".equals(rs.getString(2)) && !rs.getBoolean(3),
                        rs.getLong(4),rs.getString(5),rs.getBigDecimal(6)), id);
        require(docs.size() == 1, "Documento inexistente");
        return docs.getFirst();
    }
    private static BigDecimal euros(BigDecimal valor) {
        require(valor != null, "Montante obrigatório");
        try { return valor.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException erro) { throw new BadRequestException("Montante exige cêntimos exactos"); }
    }
    private static void require(boolean teste, String mensagem) { if (!teste) throw new BadRequestException(mensagem); }
    private record Documento(String tipo, boolean emitido, long cliente, String moeda, BigDecimal total) {}
    private record Credito(long cliente, String moeda, BigDecimal valor) {}
    private record Pedido(long nota, long pendente, BigDecimal valor, String utilizador) {}
    private record PendenteOrigem(long id,long cliente,String moeda,BigDecimal valor) {}
}
