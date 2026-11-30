# Ordem 10 — Primeira instalação: provas e condições

30/11/2026. Base integrada `b71855886c1381cce2e03a5149f44d8e6538420a`. Esta análise reutiliza provas existentes; não realiza ensaios, validação fiscal produtiva ou activação. A [consolidação M04](../m04-fiscal-evidence/SAFT_CONSOLIDATION.md) é o contrato histórico de campos e famílias; o quadro seguinte actualiza o estado demonstrativo posterior sem o reescrever.

## Recomendação executiva

**Primeiro impedimento concreto:** o dossier consultado não identifica e comprova a instalação comercial, o seu release e a lista efectiva das operações que estarão habilitadas. Sem esse inventário não é possível verificar se a cobertura fiscal é completa para a instalação nem ligar as restantes provas ao destino. A demo sintética não preenche essa lacuna.

**Próximo trabalho:** constituir a ficha da instalação candidata e um manifesto com emitente, estabelecimento/exercício, produtor/programa, release e hash do artefacto, configuração e operações efectivamente habilitadas ou históricas; confrontar cada família e fonte com o contrato SAF-T. Em paralelo, recolher os comprovativos de assinatura, séries e certificação abaixo, sem expor chaves. A Administração deve identificar e aprovar o destino, release e perímetro propostos; a conformidade legal, a obrigação e o estado de certificação são factos a comprovar com os responsáveis competentes, não escolhas dispensáveis. Qualquer alteração à aplicação e activação produtiva requer decisão própria.

## Perfil e operações previstos

| Tema | Conclusão e limite | Evidência |
| --- | --- | --- |
| Perfil | A Administração confirmou facturação própria, sem contabilidade estatutária integrada nem facturação por terceiros. **F é o perfil de referência**, sujeito a confirmação de conformidade legal; não se infere I do FinancialCore. | [Deliberação F / FT-EUR](../m04-fiscal-evidence/SAFT_PROFILE_DECISIONS.md#deliberação-f--ft-eur); [contrato](../m04-fiscal-evidence/SAFT_F_FT_EUR.md) |
| Operações | FT/EUR é o primeiro incremento aprovado. FT, FR paga integralmente e RC foram posteriormente demonstrados em ambiente sintético; isso não identifica nem aprova automaticamente a lista da primeira instalação comercial. Precisam de inventário as operações, regimes, moedas, tipos, séries e histórico efectivamente habilitados. | [P12-02](../m04-fiscal-evidence/SAFT_PROFILE_DECISIONS.md); [PR 77](https://github.com/amgsrosario/fac/pull/77); [PR 79](https://github.com/amgsrosario/fac/pull/79) |

## Cobertura SAF-T demonstrada e limites

| Prova | O que foi demonstrado | O que permanece por comprovar |
| --- | --- | --- |
| [Ordem 02 / PR 72](https://github.com/amgsrosario/fac/pull/72), merge `eb9f970` | FT/EUR incluindo FT anulada; XML descarregado e validado por XSD; reconciliação e recusa sem descarga perante falta de assinatura ou operação fora de âmbito. | Só demonstração sintética, não todos os documentos do destino. |
| [Ordem 03 / PR 74](https://github.com/amgsrosario/fac/pull/74), merge `e0dd2f9` | FT e RC integral no mesmo período; vínculo, valores, saldo zero e XML XSD. | O alcance inicial limitado foi posteriormente alargado pela Ordem 07. |
| [Ordem 05 / PR 77](https://github.com/amgsrosario/fac/pull/77), merge `0b90448` | FR/EUR com pagamento integral no acto, recebimento único, PDF e XML XSD; regressão FT/RC e testes de repetição/rollback. | Não prova cobertura geral de outras moedas, regimes ou modalidades. |
| [Ordem 07 / PR 79](https://github.com/amgsrosario/fac/pull/79), merge `d3b77fc` | Dez RC para uma FT, um RC imputado a duas FT, clientes distintos, recusa de vínculo em falta; FT de 30/10 e RC de 02/11 em XML separados validados, sem duplicar vendas. Revisão independente favorável a `db8e2343b93d2c933cdf3e609d0ade529145e308`. | Ensaios e decisão CreditAmount/TotalCredit limitados à demo sintética; não homologam tratamento fiscal produtivo. Outros regimes, descontos, anulações de recibos e condições não demonstradas exigem confronto próprio segundo o perímetro real. |
| [Demo combinada / PR 80](https://github.com/amgsrosario/fac/pull/80), merge `d2ab224` | A Administração confirmou a interface e o período misto na porta 18162. Código ensaiado e revisto `2031a2b060d7ceabad3ed2694e5b6f7bcf7f8fd9`; XML 01–27/11/2026 XSD, 9 documentos, 13 recibos e 14 imputações, 553,50 € de recebimentos; SHA-256 `851f5830db03b644d3030c858fa16f2d593c391ed08efe93595d8e0f2833ee3b`. | Não é prova de aptidão comercial, nem implica que a porta esteja actualmente activa. |
| Famílias e campos | O contrato identifica exigências para Supplier quando aplicável, MovementOfGoods, WorkingDocuments, Payments e campos condicionais. | A aplicabilidade e fontes completas ao destino ainda não estão provadas. Não se presume que a ausência de uma família na demo autorize omiti-la no destino. [Consolidação](../m04-fiscal-evidence/SAFT_CONSOLIDATION.md); [contrato de completude](../m04-fiscal-evidence/SAFT_F_FT_EUR.md). |

A validação XSD prova estrutura, não a correcção fiscal nem a completude. A ausência de fonte obrigatória ou operação sem cobertura deve continuar a impedir uma entrega incompleta.

## Identidade e condições em falta

| Condição | Prova ainda necessária | Fonte |
| --- | --- | --- |
| Emitente e instalação | Ficha oficial do emitente, estabelecimento/centralização e exercício, configuração e identidade do destino. | [P12-03](../m04-fiscal-evidence/SAFT_F_FT_EUR_P12_03.md) |
| Produtor, programa e release | Identidade e titularidade, versão, commit e SHA-256 do binário comercial, manifesto e aprovação de disponibilização. | [P12-03](../m04-fiscal-evidence/SAFT_F_FT_EUR_P12_03.md) |
| Assinatura e chave | Fonte legítima da assinatura integral e versão histórica da chave por documento, verificáveis e vinculadas à emissão; contrato D-SIGN. A identidade sintética e Q/R do QR não são essa prova. | [M4-14](../m04-fiscal-evidence/SAFT_CONSOLIDATION.md#m4-14--assinatura-por-documento); [P12-03](../m04-fiscal-evidence/SAFT_F_FT_EUR_P12_03.md) |
| Séries | Séries reais elegíveis e sua configuração, autoridade e comunicação à AT quando aplicável, ligadas ao emitente, tipos, release e histórico. DEMO26/FR26 são sintéticas. | [M4-15](../m04-fiscal-evidence/SAFT_CONSOLIDATION.md#m4-15--payments-n05-44--n07); [PR 79](https://github.com/amgsrosario/fac/pull/79) |
| Certificação | Enquadramento e obrigação aplicável, evidência oficial do estado e número quando aplicável e correspondência ao produtor, programa e release. A falta de prova no dossier não demonstra isenção nem inexistência. | [P12-03](../m04-fiscal-evidence/SAFT_F_FT_EUR_P12_03.md); [H2-08](../../fiscal/h2-08/DECISIONS.md) |

## Referência funcional e C6

A Ordem 06 aprovou o visual de SAF-T e diagnosticou a recusa da combinação; a Ordem 07 alargou o exportador por vínculos, e o PR 80 reuniu visual e exportação. O [PR 81](https://github.com/amgsrosario/fac/pull/81), merge `b718558`, encerrou o C6 **sem alteração funcional**; ver [provas e limite do prazo não ensaiado](../c6-encerramento/REGISTO.md). O [PR 76](https://github.com/amgsrosario/fac/pull/76) é fonte histórica das Ordens 01–05, mas a sua referência à 18112 e ao C6 aberto não descreve o estado posterior; não foi integrado por esta análise.
