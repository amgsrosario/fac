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
