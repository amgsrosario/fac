# Ordem 21 — candidata sintética para validação fiscal

Referência integrada `feature/visual-redesign`: `363a1a4017a7719b69fa334b795531383e261edd`. O código ensaiado é a variante de demonstração `ae8870d5aa1db7d0c9afffcb512163b3ce82b6f8`, baseada no funcional `ea16201213f59c4e5f331244c5c228c0d62eeafe`; a comparação com a referência integrada apresenta apenas documentação de fecho e a autorização do cluster sintético na guarda de assinatura. JAR SHA-256 `2ab1631dc9c77b79f4fe5867e52c5fde23252e3b326ea80333b90eb048f33e5b`.

Candidata: `http://127.0.0.1:18352`, base `fac_demo`, cluster `7715495331504304166`, V40. FT/DEMO26, FR interna FRE/FR26, NC/NC26 e RC/DEMO26 estão configurados; única moeda EUR e regime CON no catálogo. Assinatura, captura de prova e SAF-T sintéticos estão activos; Flyway e seed no arranque estão desligados. As autorizações de cluster e os artefactos são exclusivamente demo.

| Operação | Prova na candidata | Limite |
| --- | --- | --- |
| FT | FT DEMO26/7, 123,00 €, base 100,00 €, IVA 23,00 €, PDF e XML. | Primeiro incremento aprovado; validação fiscal comercial e provas do destino continuam necessárias. |
| NC | NC NC26/1, 12,30 €, referência à FT e linha de origem, PDF e XML. Saldo FT 123,00 → 110,70 €. Criada e emitida no navegador na Ordem 20 com o mesmo código funcional e configuração. | NC anulada está fora do exportador; resíduos históricos e diferenças acumuladas de IVA mantêm bloqueios pendentes de validação fiscal. Crédito autónomo/compensação têm provas anteriores mas não foram repetidos nesta verificação. |
| RC | RC DEMO26/3 de 20,00 € e /4 de 90,70 €, saldos 90,70 € e zero; PDFs, conta histórica e XML. | Inclusão no perímetro comercial por decidir segundo actividade do emitente; limites dos descontos e prova documental mantêm-se. |
| FR | FRE FR26/1, 123,00 €, cartão, um movimento integrado, saldo na emissão zero; PDF e XML. | Inclusão comercial por decidir segundo actividade; anulação ou quitação sem prova está fora da cobertura demonstrativa. |

A interface mostra FT, FR e NC no editor de documentos; o RC tem percurso próprio em Recebimentos. A API autenticada devolve esses quatro tipos e as quatro séries. Foram exercidas as operações aceites via interface e os respectivos pedidos da aplicação. Não se ensaiaram exaustivamente todos os corpos possíveis da API, permissões nem configurações fora do catálogo sintético; não se afirma que toda a configuração comercial esteja delimitada.

O XML `SAFT-20261130.xml` foi descarregado pela aplicação, passou o XSD SAF-T (PT) 1.04_01 e tem SHA-256 `72b2e6b0d905f74838c0dd304b3a8f7cfdbf8ed1fd512c4961e4ba77ba73f50f`. Contém FT, NC e FR (SalesInvoices: 3, bases TotalCredit 200,00 e TotalDebit 10,00) e os dois RC ligados à FT (Payments: 2, TotalCredit 110,70). O pagamento integrado da FR não consta duplicado em Payments. PDFs sintéticos FT, NC, FR, RC3 e RC4 e capturas estão nesta pasta. A prova de 23/06 na Ordem 20 inclui FT anulada e passou XSD.

O emissor comercial, o destino e a actividade continuam por identificar. A Administração deve decidir a inclusão de RC, FR e NC no perímetro inicial com parecer fiscal, incluindo os casos excluídos. Faltam prova e configuração no destino comercial, identidade e versão histórica da chave, séries, certificação e decisão de activação. O PR #92 é independente. O legado mantém a autoridade e o ponto 6 da Fatia 1d continua em aberto.

## Evidência e alcance do fecho

As provas permanecem no ThinkPad em `ordem21-runtime/`, junto ao checkout de trabalho: `SAFT-20261130.xml`, `FT.pdf`, `NC.pdf`, `FR.pdf`, `RC3.pdf`, `RC4.pdf` e as capturas `tipos-ui.png`, `fr.png`, `recebimento-20.png`, `recebimento-90.70.png`, `cobrancas-final.png` e `saft-sucesso.png`. O XML identificado acima é o ficheiro descarregado; a validação XSD comprova a estrutura, não o enquadramento fiscal comercial. A prova de FT anulada de 23/06/2026 permanece em `ordem20-repeticao-runtime/SAFT-20260623.xml`, SHA-256 `6f0ffd468dca208d07bbc4bb34d2fc20fc65502e63c35458014f751f49dbf9df`.

Os PDFs arquivados têm os seguintes SHA-256: FT `cf8a3908b86d6215a7800ec452779236e23ebe08f19eeaba790dcefd701ff901`; NC `c7ffa1555b05060e2d0421996175959a757a1e87975aee9fa5dac30194e7b52c`; FR `5e18eb7e21d3eef12a0b5f3c7baefc0b2f5f69a0f5d3771db18d13a525a8641d`; RC3 `f35342eecdb9866a2f4ccbfae688a7da582b8a08449ceafb216337081237e906`; RC4 `6db57f94c258bb90e904bfe2d0af152682e817ae8e2d872216af05f2ca6ec6c9`.

A validação é demonstrativa e limitada aos casos e à configuração identificados. A decisão sobre o PR #92, assinatura produtiva, certificação e activação comercial é autónoma. Este registo não decide a inclusão comercial de recibos, facturas-recibo ou notas de crédito nem encerra o ponto 6 da Fatia 1d.
