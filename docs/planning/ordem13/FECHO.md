# Ordem 13 — aceitação da validação técnica integrada

**Decisão comunicada pela Administração AR2:** validação técnica integrada do commit `db1d25244c9da6a1ec0154f2a9c8be824ff8531d` aprovada no âmbito de demonstração. A decisão foi transmitida na mensagem da Administração nesta sessão em 30/11/2026; este registo não atribui ao texto uma assinatura externa. A recuperação demonstrada constitui evidência **parcial** para os pontos 2 e 6 da Fatia 1d. A actualização da demo Ubuntu com a base histórica e o retorno ao legado após novas escritas continuam por demonstrar. A aprovação não autoriza instalação comercial, assinatura produtiva, certificação ou activação.

## Identidade e instalações

O [commit ensaiado](https://github.com/amgsrosario/fac/commit/db1d25244c9da6a1ec0154f2a9c8be824ff8531d) parte da linha integrada `a99a501bfded9560a01225e487622e02d4b9858b`; acrescenta exclusivamente o identificador do cluster sintético autorizado à lista do assinador demo. A aprovação demonstrativa **não é um merge do código na linha de referência**. JAR SHA-256 `dca46b29b52da602c74ed60d4a1fcfd2735afd7ae5907b3fbc71670a37d2afee`; frontend com `VITE_FAC_SAFT_DEMO=true`, manifesto SHA-256 `c3dc8d432580967999f16956266023b7c8d3ef6bd3909394f4393a8feca8bf3b`.

- **18182:** instalação sintética para experimentar os circuitos; cluster PostgreSQL `7713929963589115942`, base `fac_demo`. Assinatura exclusivamente de demonstração no destino autorizado; Flyway desactivado durante os ensaios.
- **18192:** instância que consultou a cópia restaurada; cluster PostgreSQL distinto `7713938508013379622`, base `fac_demo`, V39. Assinatura e Flyway desactivados. A prova foi de **consulta**, sem alteração dos documentos; a interface ainda apresenta acções de anulação, pelo que não se afirma aplicação tecnicamente apenas de leitura.

As portas identificam as instâncias utilizadas; este documento não garante a sua disponibilidade futura ou arranque automático.

## Evidência aceite

| Critério | Resultado e evidência |
| --- | --- |
| FT, PDF e RC | A FT DEMO26/10 de **123,00 €** foi emitida e o PDF aberto; o RC DEMO26/3 liquidou-a integralmente. Na aplicação restaurada, [recibo e vínculo](evidencias/recibo.png) apresentam saldo posterior **0,00 €**; [FT consultada](evidencias/ft.png) e [conta corrente](evidencias/recebimentos.png). PDF do ensaio local `ordem13-runtime/FT-DEMO26-10.pdf`, SHA-256 `f9aeaf51a55370bbdc2cf4e9b1a7cba2b2f66185c1b12076455000202884de80`. |
| FR no acto | FRE FR26/1, **123,00 €** por cartão, um único recebimento e saldo zero. [FR consultada após restauro](evidencias/fr.png); unicidade e saldo conferidos na base e no [parecer complementar](evidencias/PARECER.md). |
| SAF-T | XML descarregado pela interface para **30/11/2026**, validado XSD 1.1: cinco vendas, base **500,00 €**, IVA **115,00 €**, total **615,00 €**; um RC de **123,00 €** ligado à FT /10. A FR não gera Payments duplicado. [Reconciliação](evidencias/reconciliacao.log); XML original local `ordem13-runtime/SAFT-misto.xml`, SHA-256 `be3ccf62c2274f619099de9fbe73037654a3f770e1976c809290c729737beaf0`; XSD 1.04_01 SHA-256 `292c0ab4611e3f5a0cdf2abb4e62d9bd41254dc2e76a1fae4d35a8b132d79350`. Não se reproduz aqui material de assinatura. |
| Emissão concorrente | No JAR final, dois pedidos ao mesmo rascunho produziram **200/409**, uma FT /7 e um pendente; dois rascunhos distintos produziram **200/200** e FT /8 e /9. [Respostas](evidencias/concorrencia-http.json); dois testes MockMvc no commit final também passaram. |
| Cópia, restauro e arranque | Backup local `ordem13-runtime/backup-fac-demo.dump`, SHA-256 `92bfc1007834235f2cdd9ac2329f13c593ff96e3bef4aa00977b7001c5d9ad0b`. [Comparação](evidencias/restauro-comparacao.json): documentos, pendentes, recibos, vínculos, FR e posições iguais. O mesmo JAR arrancou sobre o segundo cluster e permitiu consultar a FT, o RC e a FR. |

Os ficheiros indicados como locais permanecem na área de execução do ThinkPad, não são distribuídos no repositório; os respectivos hashes identificam os originais. As capturas e sumários sintéticos ligados acima são cópias documentais.

## Revisão independente e limites

O [parecer inicial](evidencias/PARECER-INDEPENDENTE.md) foi favorável à aceitação demonstrativa, com reserva de arranque da aplicação restaurada. O [parecer complementar](evidencias/PARECER.md) confirmou o arranque e as consultas e **levantou essa reserva específica**. O parecer inicial conserva a descrição do que faltava na data da primeira revisão; o complementar é posterior.

O seed inicial falhou porque tentou emitir e anular na mesma transacção enquanto capturava provas; a transacção foi revertida. O carregamento foi retomado com captura desactivada apenas para os dados sintéticos históricos de Junho. Por falta de prova original, períodos que incluam esses documentos podem ser recusados na exportação; não se generaliza o ensaio de 30/11 a todos os períodos. C6 permanece encerrado sem alteração funcional. Não foi demonstrada actualização da demo Ubuntu com dados históricos nem reversibilidade para o legado após novas escritas; não se declaram cumpridos integralmente os pontos 2 e 6 da Fatia 1d.
