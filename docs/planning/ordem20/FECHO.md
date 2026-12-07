# Ordem 20 — fecho demonstrativo

A Administração aceitou a Ordem 20 no âmbito demonstrativo. O [PR #93](https://github.com/amgsrosario/fac/pull/93) integrou em `feature/visual-redesign` o commit funcional revisto `ea16201213f59c4e5f331244c5c228c0d62eeafe`; o merge é `c92efe97b0163ac77dc98d3411a519b025e7f72a`. A variante de demonstração `ae8870d5aa1db7d0c9afffcb512163b3ce82b6f8` difere apenas pela autorização específica do cluster sintético e não integra o PR. O JAR ensaiado dessa variante tem SHA-256 `2ab1631dc9c77b79f4fe5867e52c5fde23252e3b326ea80333b90eb048f33e5b`.

## Provas aceites

- **Instalação de raiz:** cluster sintético autorizado `7715495331504304166`, base `fac_demo`, aplicação das migrações V1–V40. A candidata foi demonstrada em `http://127.0.0.1:18352`; esta referência não afirma disponibilidade após reinícios.
- **Actualização:** uma cópia sintética V39 com o esquema experimental da Ordem 19 foi actualizada pelo Flyway para V40. As contagens e impressões digitais de 14 tabelas de documentos, linhas, vínculos, créditos, compensações, pendentes e provas coincidiram antes e depois. A V40 recusou uma cópia em que uma guarda da prova de recibo tinha sido deliberadamente desactivada, sem aplicar a migração.
- **Retoma:** uma falha SQL induzida antes da anulação deixou a FT DEMO26/4 emitida com prova de assinatura. Na retoma, o seed anulou a factura prevista e concluiu com seis documentos, uma anulação e zero problemas reportados. A prova refere-se ao cenário de falha ensaiado.
- **Nota de crédito no navegador:** a FT DEMO26/7 de 123,00 € e a NC NC26/1 de 12,30 € foram criadas pela interface, com selecção da factura e da linha de origem. O saldo da FT passou para 110,70 €. O PDF e o SAF-T coincidem: base 10,00 €, IVA 2,30 € e total 12,30 €.
- **SAF-T:** o XML de 30/11/2026 descarregado pela aplicação passou o XSD, com SHA-256 `265934b80be81091c8fbe76ca211def57aaf415ef62442b398ee618a33313c06`. O XML de 23/06/2026 também passou, SHA-256 `6f0ffd468dca208d07bbc4bb34d2fc20fc65502e63c35458014f751f49dbf9df`; a FT DEMO26/4 consta com estado `A`, 139,48 €, excluída do total activo de base de 1.020,40 €.
- **Testes e revisão:** passaram 28 testes dirigidos. O parecer independente foi favorável ao commit funcional no âmbito sintético; o revisor revalidou os XML pelo XSD e examinou os registos, PDF e capturas.

Os ficheiros descarregados e as capturas encontram-se no ThinkPad em `ordem20-repeticao-runtime/`; as comparações da actualização estão em `ordem20-final-runtime/antes-commit-experimental.txt` e `ordem20-final-runtime/depois-commit-experimental.txt`, no ambiente de trabalho da ordem. Os detalhes e limites constam também da descrição do [PR #93](https://github.com/amgsrosario/fac/pull/93).

## Limites e matérias reservadas

O revisor não repetiu pessoalmente a migração nem a navegação; verificou os respectivos registos e capturas. As impressões digitais comprovam a preservação das tabelas comparadas, não a autenticidade criptográfica histórica. O teste de retoma não cobre todos os tipos possíveis de interrupção. O XSD comprova a estrutura do XML, não uma aprovação fiscal comercial. A comparação estrutural da V40 é conservadora e pode recusar versões de PostgreSQL que apresentem o catálogo de forma diferente.

A referência da porta 18332 e os seus dados devem ser preservados. O legado mantém a autoridade operacional e o ponto 6 da Fatia 1d continua por demonstrar. O [PR #92](https://github.com/amgsrosario/fac/pull/92), a validação fiscal comercial, a certificação, a assinatura produtiva e a activação produtiva mantêm decisões próprias.
