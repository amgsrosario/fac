# Ordem 15 — diagnóstico do retorno ao legado

O Executivo aceitou o diagnóstico em mensagem nesta sessão. O ponto 6 da
Fatia 1d permanece **por demonstrar**, condicionado pelo impedimento da etapa 1.

Na árvore integrada `b213da18ee1cf7b84ab060c37d742223181f6d71`, não foi
identificado um procedimento operacional suportado que transfira a autoridade
de escrita, leitura e anulação para o novo núcleo e permita o retorno ao legado.
O [emissor interno de recibos](../../../src/main/java/com/ar2lda/fac/financial/FinancialReceiptIssuer.java)
não é invocado pelo circuito operacional legado e não actualiza o saldo de
`Pendente`; as [projecções](../../../src/main/java/com/ar2lda/fac/financial/FinancialReceiptProjections.java)
mantêm a activação operacional bloqueada. A
[reconciliação](../../../src/main/java/com/ar2lda/fac/financial/FinancialReconciliation.java)
é diagnóstica e não executa a transferência ou o retorno. A revisão independente
em leitura confirmou o impedimento.

Não foram executadas a passagem, as liquidações parcial e integral, o retorno ou
a reconciliação solicitada entre os três momentos. Não se demonstrou que o
legado reconheça novas escritas do núcleo, nem a continuidade da numeração após
retorno. A prova da Ordem 13 sobre restauro não substitui este ensaio.

O legado mantém a autoridade operacional. Aguarda-se decisão executiva sobre a
necessidade de transição no âmbito aprovado. A Ordem 15 não autoriza alterações
ao núcleo ou às instalações existentes; nenhuma foi efectuada neste diagnóstico.
