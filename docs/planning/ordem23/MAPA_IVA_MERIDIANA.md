# Mapa de IVA — catálogo sintético Meridiana, Continente

**Critério de IVA da demonstração: cumprido**, por determinação da Administração, para os artigos activos e os pressupostos descritos neste mapa. TRINT permanece inactivo; o enquadramento comercial e a reactivação do serviço intracomunitário exigem validação própria. Os documentos históricos conservam os valores de emissão.

Apuramento de 09/12/2026 na demo `http://127.0.0.1:18427`, base `fac_demo`, cluster `7716621514629976102`. O mapa refere-se a operações nacionais normais, salvo a indicação específica de TRINT. A Administração confirmou que os vinhos são comuns, tranquilos, sem gás e não fortificados; que o cabaz contém bens sujeitos a 6% e 13% e tem embalagem de valor muito reduzido; e que os serviços são autónomos. As observações das fichas activas foram actualizadas com estas características. Um cenário com outras características exige novo enquadramento.

| Código | Artigo | Venda inicial observada | Venda actual/proposta | Fundamento e limite |
| --- | --- | --- | --- | --- |
| AZ075 | Azeite Virgem Extra 0,75 L | 6% | 6% | Lista I, verba 1.5.1; o seed anterior indicava 13%, corrigido para 6%. |
| AZ5L | Azeite Virgem Extra 5 L | 6% | 6% | Idêntico ao AZ075; seed anterior corrigido de 13% para 6%. |
| CABAZ | Caixa Presente Alentejana | 23% | 13% | Bens a 6% e 13%, embalagem de valor muito reduzido: artigo 18.º, n.º 4, alínea a), CIVA, sob o pressuposto de que conservam individualidade. Corrigido no seed e na ficha. A lista discriminada dos bens não foi fornecida. |
| PREPCAB | Serviço de Preparação de Cabaz | 23% | 23% | Serviço autónomo tributado no Continente, taxa normal do artigo 18.º; se passar a ser acessório de outra operação, reavaliar o artigo 16.º. |
| TRNAC | Transporte Nacional | 23% | 23% | Serviço autónomo nacional de transporte de bens, sujeito a taxa normal; se for acessório de venda, reavaliar. |
| VBREG | Vinho Branco Regional | 13% | 13% | Vinho comum confirmado, Lista II, verba 1.10. Seed anterior indicava 23%, corrigido. |
| VTRES | Vinho Tinto Reserva | 13% | 13% | Vinho comum confirmado, Lista II, verba 1.10. Seed anterior indicava 23%, corrigido. |
| TRINT | Transporte Intracomunitário | 23% | **Inactivo; sem taxa portuguesa proposta** | Cliente sujeito passivo noutro Estado-Membro: a localização e eventual inversão exigem enquadramento próprio; a demo nacional não suporta o circuito de serviços. A Administração autorizou desactivar. Não equivale a uma isenção ou taxa zero. |

As categorias de compra foram igualmente alinhadas para o pressuposto de aquisições nacionais normais: azeites 6%, vinhos comuns e cabaz 13%. Aquisições em regimes diferentes exigem enquadramento próprio. A descrição de TRINT não identifica Estado, estabelecimento e NIF/estatuto do cliente nem regra de localização; esses dados e a validação do circuito são indispensáveis antes de reactivar. Não se pode concluir que todo o transporte a particular seja nacional: intracomunitário descreve também o trajecto entre Estados-Membros.

Fontes: [Listas I e II do CIVA — AT](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/codigos_tributarios/civa_rep/Pages/c-iva-listas.aspx); [artigo 18.º do CIVA — AT](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/codigos_tributarios/civa_rep/Pages/iva18.aspx); [artigo 16.º do CIVA — AT](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/codigos_tributarios/civa_rep/Pages/iva16.aspx); [informação vinculativa sobre transporte de bens — AT](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/informacoes_vinculativas/despesa/civa/Documents/INFORMACAO_16210.pdf); [informação vinculativa sobre conjuntos e embalagem — AT](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/informacoes_vinculativas/despesa/civa/Documents/INFORMACAO_17800.pdf).

## Origem e preservação

Os dados iniciais `src/main/resources/demo/demo-base.sql` atribuíam azeite a 13%, vinho comum a 23% e cabaz a 23%; foram corrigidos nos commits `b59d2b9`, `10548cc` e `a120dd0`, respectivamente. Na ficha viva, antes desta tarefa, os azeites e vinhos já tinham sido alterados para 6% e 13%; não foi encontrada auditoria de artigos que permita atribuir a alteração ou precisar o momento. O cabaz foi corrigido na ficha de 23% para 13%. O TRINT foi desactivado na ficha e no seed no commit `f80e0e1`, mediante autorização expressa. Os campos de IVA de compra dos bens activos foram alinhados com as hipóteses nacionais acima. No editor, a selecção copia `artigo.ivaVendaId`; o serviço da linha usa essa categoria e o motor aplica a matriz do regime. O editor permite alterar manualmente a categoria e a API aceita a categoria enviada; a prova é do percurso sem alteração manual, não uma garantia de que o utilizador não pode escolher outra taxa.

A FT DEMO26/1 da Administração permanece emitida com AZ075 a 13%, IVA 1,63 EUR e total 14,13 EUR. É um documento histórico sintético com taxa incompatível com o azeite no cenário confirmado; não foi alterado automaticamente. Cabe decidir o tratamento demonstrativo apropriado. Os dumps das tabelas de documentos, linhas, recibos, pendentes e séries antes e depois das alterações de catálogo coincidem (SHA-256 `6dea5ad6ba4a9e55e9bd7bf3a0a1e4ff88e9e14ec0f08afdaf2036f66e69c56a`).

## Prova sintética na base separada

Na instalação de ensaio `7716613747729997862`, código `7c5c622`, foram emitidas pela interface facturas com base de 100,00 EUR. A ficha seleccionada, o documento, os PDFs e o XML concordaram:

| Factura | Artigo | Taxa | IVA | Total | PDF em `ordem23-runtime/` |
| --- | --- | ---: | ---: | ---: | --- |
| FT DEMO26/13 | AZ075 | 6% | 6,00 | 106,00 | `IVA-FINAL-AZ075.pdf` |
| FT DEMO26/14 | VBREG | 13% | 13,00 | 113,00 | `IVA-FINAL-VBREG.pdf` |
| FT DEMO26/15 | CABAZ | 13% | 13,00 | 113,00 | `IVA-FINAL-CABAZ.pdf` |
| FT DEMO26/16 | TRNAC | 23% | 23,00 | 123,00 | `IVA-FINAL-TRNAC.pdf` |

O XML `ordem23-runtime/SAFT-IVA-FINAL-20261209.xml`, descarregado pela aplicação, passou o XSD SAF-T (PT) 1.04_01; SHA-256 `1400ea32c391ee5a40086f9ca35d3c56cdf1b543972e80b03de6cb1cc67dc51b`. Inclui nove facturas no total, incluindo a FT DEMO26/8 de ensaio anterior, que preserva vinho a 23% anterior à confirmação de vinho comum. Este histórico não deve ser interpretado como taxa correcta para vinho comum.

No ensaio, a API recusou adicionar TRINT inactivo com HTTP 400; uma linha inserida quando activo e depois desactivada foi recusada na emissão com o mesmo erro, preservando o rascunho e o numerador. A alteração está em `7c5c622`, backend activo na 18427; permite explicitamente a rectificação de documentos históricos por NC. Os testes dirigidos passaram. A revisão independente da árvore `bd4dba4` foi favorável com reservas para o IVA demonstrativo: não encontrou registo independente das respostas HTTP, não repetiu o XSD e assinalou que a composição discriminada do cabaz não foi fornecida. O código de execução ensaiado foi `7c5c622`; a diferença posterior inclui o mapa e alterações às observações do seed. Uma base nova isolada, sem assinatura nem documentos, foi migrada e carregada com o seed após as correcções de taxas e desactivação do TRINT; apresentou os valores esperados. As últimas alterações de texto das observações não foram repetidas nesse carregamento.
