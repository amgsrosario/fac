# Ordem 19 — diagnóstico e contrato de trabalho

Base: `c8ce94557ba1d3d7b7aedb63cd7b5f68049c41fe` (`feature/visual-redesign`, após PR #90). O legado permanece autoridade operacional. Este documento regista trabalho em curso; não declara a Ordem 19 concluída nem autoriza produção.

## Estado observado

- Na cópia sintética, os tipos existentes são FT, FRE e RC e as séries são FT/DEMO26, FRE/FR26 e RC/DEMO26. No navegador, «Novo rascunho» mostra FT e FR; não existe NC nessa instalação. A captura inicial está em `ordem19-runtime/tipos-iniciais.png` no ThinkPad, fora do Git.
- `DocumentoComercialService.emit` restringe a demo SAF-T a FT e FR; `PendenteService.criarDeDocumento` origina dívida positiva para documentos diferidos. Habilitar NC sem um circuito específico originaria um pendente indevido.
- O exportador `SaftFtExport` restringe a cobertura a FT e FR, soma vendas em `TotalCredit` e escreve `CreditAmount`. Não existe cobertura NC nem uma referência de rectificação demonstrada.
- O diagnóstico da conta corrente lê movimentos de linhas de recibos. `PendentesListagemRepository` infere recebido como original menos pendente na consulta corrente. Sem distinguir regularizações, a redução por NC seria apresentada indevidamente como dinheiro recebido. A anulação de recibo verifica a ordem dos movimentos e não pode ignorar uma NC posterior.
- A assinatura demo restringe explicitamente catálogo, tipos, séries, cluster e identidade. A NC não está autorizada por essas guardas; a solução tem de as estender estritamente ao âmbito sintético, preservando a prova de assinatura histórica.

## Decisões e invariantes

- Administração: quando a rectificação de uma factura já recebida ultrapassar a dívida remanescente, o excedente deve ser registado como crédito do cliente. O circuito de crédito excedente ainda não foi implementado. Até o ser, esses casos não podem ser silenciosamente tratados como recebimento ou perdidos.
- O contrato OP19 aprovado, `docs/governance/INSTITUTIONAL_MEMORY.md`, determina crédito autónomo e compensação expressa, preservando posições e auditabilidade. A ordem actual exige permitir que a Administração veja a dívida actualizada após a NC; o percurso deve tornar explícita a aplicação do crédito, sem confundir compensação com recebimento ou transferir a autoridade para o novo núcleo.
- A mesma operação não pode regularizar duas vezes o mesmo valor, ultrapassar o valor disponível, criar um RC artificial, apagar movimentos anteriores ou permitir anulação que destrua uma dependência. O histórico deve preservar factura, NC, vínculo, motivo, importes, data e utilizador.
- A referência à factura e os elementos rectificados constam da [orientação da AT](https://info.portaldasfinancas.gov.pt/pt/apoio_contribuinte/questoes_frequentes/pages/faqs-00603.aspx). Para SAF-T a [AT indica DebitAmount para NC](https://info.portaldasfinancas.gov.pt/pt/apoio_contribuinte/questoes_frequentes/pages/faqs-00082.aspx); o [anexo da Portaria 302/2016](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/legislacao/diplomas_legislativos/Documents/Portaria_302_2016.pdf) descreve referências e totais. XSD comprova estrutura, não o tratamento fiscal por si só.

## Trabalho e critérios em falta

1. Definir e implementar o vínculo e os movimentos de crédito e compensação, com bloqueio concorrente, atomicidade, idempotência e auditoria. Assegurar o tratamento distinto da redução da dívida, do dinheiro recebido e do crédito excedente decidido pela Administração; actualizar consultas e listagens correntes e históricas.
2. Implementar criação e emissão NC parcial e total a partir de FT, com série demo própria, motivo, limites por documento/linhas, preservação dos snapshots fiscais, guarda de assinatura e PDF que refira a factura; testar rejeições, repetição, concorrência, anulações e factura já recebida.
3. Estender a selecção, validação e reconciliação SAF-T para NC, origem e totais de débito, mantendo a recusa de exportação incompleta e a evidência criptográfica ligada ao documento.
4. Executar na candidata isolada os dois percursos solicitados, demonstrar ausência de recebimento indevido, descarregar o XML pela interface, validar esse ficheiro pelo XSD e reconciliar os valores; aplicar regressões de FT/RC, FR e SAF-T, e revisão independente do commit final.

Ambiente preparado, sem emissão de NC: PostgreSQL `7714740883451478054`, `fac_demo`, contentor `ar2-ordem19-db`, volume `ar2-ordem19-data`; dados sintéticos copiados consistentemente da demo anterior. A Administração autorizou assinatura exclusivamente sintética neste destino. O commit demo `edeeb6d` apenas acrescenta este cluster à guarda; não representa implementação de NC. Os restantes ambientes são preservados. O ponto 6 da Fatia 1d continua em aberto.

## Continuação — 02/12/2026

O Executivo determinou que a prova inclua uma factura já recebida, crédito disponível aplicado expressamente a outro pendente e ausência de recebimento fictício. A FAQ 2793 da AT distingue recibos por importâncias recebidas dos movimentos de conta corrente já evidenciados por facturas e rectificativos: https://info.portaldasfinancas.gov.pt/pt/apoio_contribuinte/questoes_frequentes/pages/faqs-00082.aspx. A aplicação concreta e o enquadramento fiscal continuam por demonstrar; esta referência não substitui a validação do circuito.

A revisão independente das invariantes exige, além da prova por ecrã: bloqueio transaccional e idempotência entre compensações concorrentes e entre compensação e recibo; identidade de cliente e moeda; limites acumulados por factura, linha, base e imposto histórico; preservação de dependências em anulações; referência e data da factura em exportações entre períodos; e recusa de exportação se faltar prova original de assinatura. O cálculo puro em `NotaCreditoAllocation` não implementa estas garantias, nem persiste ou emite documentos.

## Trabalho experimental — 02/12/2026

O fecho monetário experimental conserva seis casas históricas e exige igualdade
exacta da base e do IVA acumulados; não exige a devolução da quantidade. O
resíduo subcêntimo e o IVA acumulado de parciais requerem parecer fiscal; ver
[nota](ARREDONDAMENTO_HISTORICO.md). Os validadores não estão ligados à emissão.

O esboço `LEDGER_DRAFT.sql` não é migração Flyway. O serviço de laboratório
não expõe operações pela aplicação e o registo de NC está desactivado. Em
PostgreSQL descartável, seis ensaios com créditos fabricados por SQL cobriram
repetição idêntica ou divergente, sobreconsumo concorrente, corrida com RC ou
anulação e rollback.
Não comprovam emissão, assinatura, vínculo fiscal, anulação de NC nem histórico.

A anulação legado foi alterada no código de trabalho para bloquear os
pendentes por ordem antes de actualizar o recibo e para actualizar o estado
lido depois do bloqueio. Na base descartável criada de raiz e migrada até V39,
quatro ensaios dirigidos verificaram ordem, RC concorrente, dupla anulação e
vários pendentes; três regressões relacionadas passaram. A revisão independente
examinou a alteração e os ensaios, sem reexecutá-los. A compensação continua
por demonstrar integrada com a emissão, as consultas e o histórico.

Uma primeira base de testes descartável recebeu inadvertidamente o ficheiro
V40 residual de `target/classes`, que foi removido antes de criar a segunda
base. Nenhuma migração foi aplicada à candidata 18272: confirmou-se o cluster
`7714740883451478054`, base `fac_demo`, Flyway V39 e execução com Flyway
desligado. O frontend foi reaberto e a aplicação responde em HTTP; o JAR
actual ainda não contém o circuito de NC.

Na segunda base descartável, `fac_nc_test`, cluster `7714752636229734438`,
aplicaram-se V1–V39 e o esquema experimental separadamente. Dois testes
verificaram a rejeição de uma referência errada ou alterada e a revalidação
da factura no momento da emissão simulada. Testes isolados verificaram a
referência no conteúdo de impressão, a sua detecção pela prova criptográfica
experimental e os limites conservadores para resíduos e IVA acumulado. Nenhum
destes ensaios assinou ou emitiu uma NC pela aplicação.

A revisão independente do protótipo assinalou que a guarda experimental ainda
não cobre todos os percursos alternativos de gravação e anulação, nem prova a
ordem de bloqueios entre emissão e anulação da factura. Faltam ainda a prova
das linhas de origem na mesma transacção, a ligação efectiva dos validadores à
emissão e a preservação das dependências após emissão. O registo de crédito
permanece explicitamente desactivado; o SQL experimental não é uma migração
aprovada. O bloqueio dos resíduos também não está ainda ligado à aplicação e
não deve ser apresentado como funcionalidade entregue.

Foi acrescentado um verificador experimental da factura de origem que
confere a assinatura e a prova histórica demo, e compara os dados fiscais das
linhas assinadas com os guardados. O teste dirigido recusa alteração do IVA,
factura anulada e falta da prova original. Este verificador ainda não é
chamado pela emissão e não estabelece, por si, a imputação de cada linha da
NC a uma linha da factura; o circuito continua fechado.

Continuação: o esboço experimental inclui agora um vínculo de cada linha de
rascunho à linha da factura, e o formato experimental de assinatura inclui
esses identificadores. No PostgreSQL descartável, um teste recusou uma linha
de outra factura, a troca da factura com vínculos existentes e a remoção de
um vínculo depois da emissão simulada. Outro teste, com RSA efémera e base
simulada, recusou a alteração de um identificador assinado. A revisão
intermédia encontrou dependências ainda não resolvidas: provar os montantes e
limites acumulados das linhas na mesma transacção, ligar essa prova ao registo
financeiro e validar concorrência e anulação no circuito real. A protecção
contra troca da factura foi acrescentada após essa revisão; requer revisão
novamente. Estes testes não constituem emissão assinada pela aplicação.

Continuação de 03/12: na base descartável, guardas experimentais recusaram a
anulação da FT com NC activa e a anulação da NC com crédito registado, para
as quais ainda não existe circuito de estorno. Um ensaio concorrente com
UPDATEs simulados terminou com apenas uma das operações — emissão da NC ou
anulação da FT — concluída. A revisão intermédia pede ensaios determinísticos
dos dois sentidos, confirmação dos níveis de isolamento e prova com emissão,
assinatura e movimentos reais; assinala também percursos alternativos de
escrita e anulação ainda sem cobertura. O SQL continua fora de Flyway e a
18272 não recebeu a alteração.

Foram depois ensaiadas as duas ordens de UPDATE em transacções separadas:
primeiro a emissão simulada e primeiro a anulação. Em cada caso a segunda
operação foi recusada e os estados finais reconciliaram. Os testes continuam
limitados ao desenho SQL; não substituem a prova com o circuito real, nem
provam todos os percursos alternativos, efeitos financeiros ou o nível de
isolamento da candidata final.

A verificação ordenada foi reforçada observando a espera efectiva por lock no
PostgreSQL e as mensagens específicas de recusa; o revisor aceitou essa prova
limitada, sem a reexecutar. Um ensaio SQL separado recusou o resíduo histórico
e reverteu a emissão simulada, o crédito e a rectificação, preservando o saldo.
O protótipo distingue agora a aplicação à origem do crédito remanescente. Os
testes sequenciais e uma corrida simulada impediram o consumo duplo no caminho
experimental e não criaram recibo. A revisão mantém reservas sobre inserções
directas ou alternativas, integridade de movimentos até ao commit, actor e
auditoria, estornos, limites subcêntimo e prova do circuito real. Nenhuma
destas experiências activa a emissão de NC na aplicação.

No laboratório, a aplicação à origem e a compensação passaram a actualizar
o pendente por triggers na mesma transacção; uma guarda adicional verifica o
saldo disponível também numa inserção directa de compensação. Dezassete
ensaios experimentais passaram após esta alteração. O esquema não é uma
migração activa: a confirmação da autoridade de escrita, a ligação à
emissão e a revisão do desenho permanecem necessárias.

Na base descartável `fac_nc_commit_test`, uma guarda diferida experimental
recusou a emissão simulada sem crédito; outra recusou a ausência de linhas
rectificadas ou da redução da dívida de origem. Nos três casos, a transacção
reverteu o estado e manteve o saldo anterior. A transacção completa simulada
passou de 123,00 € para 86,10 €. A prova de assinatura usada no ensaio foi
fabricada e não comprova assinatura criptográfica nem emissão pela aplicação.
As guardas diferidas não demonstram por si só integridade perante todos os
percursos de escrita ou alteração antecipada de constraints. A ligação à
emissão, o PDF e o SAF-T de uma NC real continuam por demonstrar.

Na continuação, passaram 57 testes dirigidos das regras de rectificação,
evidência e assinatura demo, DTO de impressão e PDF. Estes testes não ligam
o circuito de emissão. A revisão independente em leitura confirmou que o
registo financeiro continua fechado e que os verificadores de origem e de
limites ainda não são chamados pela emissão; pediu transacção única, controlo
de concorrência e histórico antes da activação. O tratamento da redução da
dívida de origem deve ser apresentado para confirmação na emissão; o crédito
remanescente só pode ser compensado por acção expressa do operador.

No laboratório foi ainda acrescentada uma guarda experimental que recusa
alterações de uma NC demo já emitida até existir procedimento de estorno.
O teste PostgreSQL confirmou a recusa de alteração do total mesmo depois de
`SET CONSTRAINTS ALL IMMEDIATE`, mantendo o total de 36,90 € e o saldo de
86,10 €. Trata-se de uma NC simulada com prova fabricada, não da emissão
assinada pretendida; não foi criada migração activa nem alterada a 18272.
Na revisão dessa guarda foi identificada uma possível interferência com a
marcação de impressão e com um segundo flush JPA. A versão experimental
permite agora marcar `impresso` sem permitir reverter essa marca ou alterar
dados do documento; o teste SQL passou. Permanecem por ensaiar o pipeline
JPA real, a reimpressão, as linhas associadas e outros percursos de escrita.

Continuação: existe uma ligação experimental de emissão NC26 ao ledger,
restrita ao perfil demo e à propriedade de activação. O serviço verifica a
prova da origem e, após assinatura e flush da NC, verifica a sua referência
assinada antes de registar o crédito na mesma transacção. O ledger aplica os
limites históricos por linha. Na base `fac_nc_commit_test`, o método financeiro
foi executado com evidência fabricada: 123,00 € passaram para 86,10 €; uma
taxa divergente provocou falha no registo e reverteu rascunho, crédito,
evidência e saldo. Isto não ensaia o serviço documental nem assinatura real.
A revisão intermédia mantém reservas sobre a semântica da quantidade,
concorrência e ciclo JPA. A base nova `fac_demo` no cluster descartável
`7714752636229734438` recebeu V1–V39 e o esquema experimental, sem assinatura;
um teste de integração recusou-a por não ter nome terminado em `_test`. Não
foi pedida nem concedida autorização de assinatura para este cluster.

Após autorização expressa, o cluster `7714752636229734438` foi acrescentado
à lista do assinador sintético e usado com a base `fac_demo`, Flyway desligado
e identidade nova. O arranque normal permitiu emitir pelo serviço a FT
`FT DEMO26/1` de 123,00 € e a `NC NC26/1` de 36,90 €; o vínculo de origem e
das linhas foi preparado directamente na base, pois a interface ainda não o
disponibiliza. A assinatura RSA/SHA-256 da NC foi verificada com a chave pública
arquivada. O pendente passou de 123,00 € para 86,10 €, sem recibo. A consulta
de impressão e duas chamadas PDF responderam HTTP 200; não foi demonstrado o
percurso no navegador. A extracção de texto dos dois PDFs confirmou o mesmo
conteúdo: NC NC26/1, FT DEMO26/1, linha original 1 e total 36,90 €; a
visualização no navegador não foi ensaiada. Os ficheiros e o texto extraído
ficaram em `ordem19-tx-runtime` na raiz da área de trabalho.

Noutro rascunho, uma falha financeira artificial identificada por
`FALHA_FINANCEIRA_ENSAIO_ORD19` causou HTTP 500. Após rollback, a NC continuou
em rascunho, sem número, evidência ou crédito; o saldo manteve-se em 86,10 €
e o numerador em 1. O trigger de injecção foi removido. A exportação SAF-T do
período respondeu HTTP 409 com «Não foi possível comprovar a configuração ou
validar o XML da demo»; nessa versão o exportador ainda não suportava NC. A experiência
não constitui aceitação nem revisão final. A 18272 respondeu HTTP 200.

Continuação experimental: os vínculos da `NC NC26/3` foram seleccionados e
guardados no navegador; a emissão de 36,90 € reduziu a `FT DEMO26/1` de
49,20 € para 12,30 €. A `NC NC26/4`, de 123,00 €, foi emitida pela interface
com origem na `FT DEMO26/2`, reduzindo o seu saldo de 123,00 € para zero.
Nenhuma das NC criou recibos. Para 30/11/2026, foi descarregado na interface
um XML com a FT DEMO26/1 e três NC de 36,90 €, com TotalCredit 100,00 € e
TotalDebit 90,00 € de base; o próprio ficheiro passou XSD 1.04_01, SHA-256
`5caf56fec905cd10dac3249dd27f28ea0dc88b427a24bec5ddd9cbfb7a563ca0`.
Esse ficheiro é anterior à FT DEMO26/2 e à NC NC26/4. XSD não comprova a
correcção fiscal. A AT, FAQ 2768, indica valores positivos em DebitAmount
para linhas de notas de crédito: https://info.portaldasfinancas.gov.pt/pt/apoio_contribuinte/questoes_frequentes/pages/faqs-00082.aspx

Continuação da recuperação: no cluster sintético autorizado, uma resposta de
compensação foi deliberadamente perdida após o serviço a receber. A repetição
pelo navegador recuperou uma única aplicação de 1,00 €; o crédito passou de
6,90 € para 5,90 € e a dívida de destino de 86,10 € para 85,10 €. Uma recusa
por 99,00 € foi também perdida e recuperada: a mensagem foi apresentada, os
saldos não mudaram e uma tentativa corrigida de 0,50 € foi aceite. As capturas
estão em `ordem19-tx-runtime/recuperacao-confirmada.png` e
`ordem19-tx-runtime/recusa-perdida-recuperada.png`, fora do repositório.
O ledger experimental mantém um resultado terminal por identificador, sem
converter a compensação num recibo.

Na regressão de cobranças, os recibos RC DEMO26/2 e RC DEMO26/3 aplicaram
10,00 € e 83,00 € à FT DEMO26/5, após crédito de 30,00 €, deixando saldo zero;
a factura e ambos os recibos permaneceram no histórico. A exportação recusou
inicialmente a sequência por desconhecer a compensação. O exportador foi
estendido para considerar os movimentos de crédito comprovados na sequência de
saldos; a integridade dos movimentos depende dos controlos imutáveis do ledger
experimental, não da assinatura da NC. A validação fiscal e a revisão final
continuam necessárias.

Conferência da Administração na candidata 18312: o PDF e o SAF-T de 1 a
30/11/2026 coincidem para a NC NC26/7. Ambos referem a FT DEMO26/4 e mostram
base de 10,00 €, IVA de 2,30 € e total de 12,30 €. Esta conferência humana
complementa a validação independente do XML e não altera o âmbito demonstrativo.

Prova de descarga directa: com o código funcional desta alteração e a guarda
sintética autorizada apenas na variante de demonstração `474a521`, o navegador
com perfil administrador descarregou, com um clique e sem abrir outro
separador, `NC-NC26-7.pdf` e `FT-DEMO26-4.pdf`. A listagem identificou a NC
como «Nota de crédito». O PDF da NC tem duas páginas: ambas contêm o título e o
aviso de demonstração; identifica a FT DEMO26/4 e apresenta base 10,00 €, IVA
2,30 € e total 12,30 €. SHA-256 dos ficheiros descarregados: NC
`a5b4a5446e6babc375cf9f11eea88188e0aa05404204ee0afec5e55084575717`, FT
`09be5a68c464014842c50ca45efc3ba33765793d002d40a3890cfde03a974899`.
As capturas e os PDFs ficam no ThinkPad em `ordem19-pdf-evidencias/`, fora do
repositório. O teste multipágina do gerador verifica também o aviso e o título
em cada página. Esta prova não modifica o PR #91.

O Executivo aceitou a melhoria de PDF em demonstração no commit funcional
`568ce3e949f29044a5f39e3b926376736bb90081`. A prova no navegador cobriu a FT e
a NC acima numa das vistas; a FR e as restantes vistas não foram ensaiadas
individualmente. A revisão independente foi favorável para demonstração e
confirmou os identificadores dos ficheiros e a diferença da variante sintética.
A apresentação da melhoria em PR próprio para `feature/visual-redesign` fica
condicionada à integração autorizada do PR #91 e à decisão da Administração.
