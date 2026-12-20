package com.ar2lda.fac.controller;

import com.ar2lda.fac.financial.RecebimentoPorContaLedger;
import com.ar2lda.fac.service.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/recebimentos-por-conta")
@PreAuthorize("@functionalAuthorization.has(T(com.ar2lda.fac.model.PermissaoFuncional).TESOURARIA_GERIR)")
public class RecebimentoPorContaController {
    private final JdbcTemplate db;
    private final RecebimentoPorContaLedger ledger;
    private final CurrentUserService users;
    public RecebimentoPorContaController(JdbcTemplate db, RecebimentoPorContaLedger ledger, CurrentUserService users) {
        this.db=db; this.ledger=ledger; this.users=users;
    }
    public record Credito(long reciboId,String documento,String moeda,BigDecimal disponivel) {}
    public record Pedido(@NotNull UUID id,@NotNull Long reciboId,@NotNull Long pendenteId,@NotNull @DecimalMin("0.01") BigDecimal valor) {}
    @GetMapping("/clientes/{clienteId}")
    public List<Credito> listar(@PathVariable long clienteId) {
        return db.query("""
                select f.id,concat(f.id_tipo_documento,' ',f.serie,'/',f.numero_documento),f.id_moeda,
                  c.valor-coalesce((select sum(a.valor) from recebimento_por_conta_aplicacao a where a.documento_financeiro_id=f.id),0) as disponivel
                from recebimento_por_conta c join documento_financeiro f on f.id=c.documento_financeiro_id
                where f.id_cliente=? and not f.anulado
                  and c.valor>coalesce((select sum(a.valor) from recebimento_por_conta_aplicacao a where a.documento_financeiro_id=f.id),0)
                order by f.data_emissao,f.id
                """,(rs,n)->new Credito(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getBigDecimal(4)),clienteId);
    }
    @PostMapping("/aplicacoes")
    public BigDecimal aplicar(@Valid @RequestBody Pedido pedido) {
        var actor=users.resolve(null,"aplicar recebimento por conta");
        return ledger.aplicar(pedido.id(),pedido.reciboId(),pedido.pendenteId(),pedido.valor(),actor.getCodigo());
    }
}
