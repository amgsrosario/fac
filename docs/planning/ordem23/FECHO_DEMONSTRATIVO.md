# Ordem 23 — registo para decisão de fecho demonstrativo

A demonstração Meridiana usa identidade, dados e assinatura sintéticos. Este registo não autoriza integração, utilização comercial, assinatura produtiva ou certificação. A decisão sobre o PR #92 é independente.

## Versões e âmbito

- Candidato funcional revisto anteriormente: `00e48d09d2ec0e960e5634a83874fe1f135a01ee`.
- Variante de ensaio `d9589f9e60a2f48d79da8877ed2ea23ef7d49284`: acrescenta a autorização exclusiva do cluster descartável `7717335637754368044` à guarda do assinador. O JAR usado tem SHA-256 `10e8dfb8dadbe1df7e2c13339e459939c9ed342f774a3483a35755ea87c67d2d`.
- A proposta de integração conserva a guarda da branch de destino, sem acrescentar as autorizações específicas dos clusters da Ordem 23. Também deixa fora as alterações de descarga de PDF, cuja decisão permanece no PR #92. Estas diferenças devem ser consideradas ao reutilizar as provas: a árvore proposta não pode assinar nesses clusters sem uma variante de autorização e não inclui o frontend de descarga ensaiado.

## Evidências

- **Demo Meridiana:** FT DEMO26/7 na base de ensaio, com PDF e SAF-T consistentes; ver [preparação](PREPARACAO.md). Na instalação entregue, a Administração emitiu a FT DEMO26/1, preservada com IVA 1,63 EUR e total 14,13 EUR. O XML original do período 01–09/12/2026, arquivado em `ordem23-runtime/SAFT-ADMIN-20261201-20261209.xml`, passou o XSD e tem SHA-256 `4d3b53f47ae4887d4cd54715f7d21cd9e7f47feece5edf0df60ccfb58572c6f3`. O PDF original não foi guardado; `FT-DEMO26-1-reimpressao-final.pdf` é uma reimpressão.
- **Histórico:** numa cópia da 18352, o procedimento terminou com `FAC_DEMO_EXISTENTE_PRESERVADA`; os dados comparados, saldos e numeradores coincidiram. O recibo anterior reimpresso manteve a identidade Alentejo Sabores. A referência foi preservada.
- **Armazém:** o seed e a demo foram corrigidos para a morada Meridiana; a FT DEMO26/8 da base de ensaio e o seu PDF comprovam a nova configuração. O snapshot da FT DEMO26/1 conserva o armazém anterior. A secção «Transporte» continua visível com «Sem transporte» porque o serviço grava a morada de carga e o PDF mostra a secção quando existe morada de carga ou descarga.
- **IVA:** o [mapa por artigo](MAPA_IVA_MERIDIANA.md) regista fontes, pressupostos, correcções e facturas de ensaio para 6%, 13% e 23%. O XML `ordem23-runtime/SAFT-IVA-FINAL-20261209.xml` passou o XSD, SHA-256 `1400ea32c391ee5a40086f9ca35d3c56cdf1b543972e80b03de6cb1cc67dc51b`. TRINT está inactivo e a recusa da sua venda foi ensaiada. O editor e a API permitem alterar manualmente a categoria de IVA.
- **Retoma de anulação:** no cluster descartável autorizado, uma falha SQL induzida interrompeu a anulação depois da emissão da FT DEMO26/4. Sem a opção explícita, a factura permaneceu emitida; com `fac.demo.resume-interrupted-seed`, ficou anulada e a verificação terminou sem problemas. Uma repetição preservou o estado. As três consultas registaram seis documentos comerciais, numerador FT 6 e uma prova de assinatura presente. Os logs e os resumos estão em `ordem23-retoma-runtime/`.

## Revisão e limites

A revisão independente foi favorável à prova demonstrativa no candidato `00e48d0` e na variante `d9589f9`. A falha ensaiada foi induzida por SQL, não uma queda real do processo; os resumos da retoma não comprovam uma comparação integral de saldos e imputações nem a igualdade byte a byte da assinatura. A composição discriminada do cabaz não foi fornecida. O revisor não encontrou um registo independente das respostas HTTP do TRINT e não repetiu pessoalmente o XSD. O XSD comprova a estrutura, não o enquadramento fiscal comercial. A revisão da árvore exacta proposta para integração é separada e necessária antes da decisão.

O cabeçalho SAF-T e a reimpressão de recibos podem reconstruir a identidade a partir da ficha actual; não se deve alterar essa ficha numa base com histórico como forma de migrar o emitente. O ponto 6 da Fatia 1d permanece em aberto.
