# Ordem 19 — rectificação de valores históricos

O motor monetário actual fecha a base e o IVA de cada linha em duas casas,
com HALF_UP. A quantidade e o preço admitem seis casas. A preservação da
base e do IVA históricos com seis casas para verificação de limites não
significa que uma NC possa apresentar fracções de cêntimo.

O [Despacho 8632/2014, pontos 2.6.7 e 3.2.3](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/legislacao/diplomas_legislativos/Documents/Despacho_n%C2%BA_8632_2014_03_07.pdf)
prevê precisão superior para cálculos e estabelece a correspondência do
GrossTotal SAF-T com o valor assinado em duas casas. O
[artigo 78.º do CIVA](https://info.portaldasfinancas.gov.pt/pt/informacao_fiscal/codigos_tributarios/civa_rep/Pages/iva78.aspx)
enquadra as regularizações de imposto; estas fontes não determinam, por si
sós, como fechar o seguinte resíduo histórico após uma NC parcial.

Exemplo: base original 100,005000 €, rectificação anterior 30,00 € e
remanescente 70,005000 €. Uma NC de 70,01 € ultrapassa o limite exacto;
70,00 € deixa 0,005000 € por rectificar. O arredondamento do total para
cêntimos é necessário, mas não decide qual o valor histórico que deve servir
de limite nem resolve a reconciliação do IVA. É necessário parecer fiscal
sobre a fonte documental autoritativa e a regra de fecho do resíduo.

Os limites conservam os valores históricos: 70,00 € é aceite como uma
rectificação parcial, mas não representa o remanescente integral. O teste
do verificador integral experimental exige igualdade exacta e recusa esse
fecho, enquanto não existir regra fiscal validada para o resíduo. O teste
também evidencia diferenças acumuladas no IVA mesmo com bases em cêntimos:
duas rectificações de 0,03 € a 23% dariam 0,02 € de IVA após arredondamento
por linha, quando o IVA original sobre 0,06 € era 0,01 €. O tratamento do
fecho dessa diferença também carece de validação fiscal.

A verificação experimental para tributação normal e isenção M07 utiliza a
taxa que lhe é fornecida, sem comprovar a sua proveniência histórica. Código
de motivo e fundamento preenchidos não comprovam por si só a isenção.
Tratamentos não abrangidos ficam por validar. Estes validadores ainda não
estão ligados à emissão: não são evidência de bloqueio na aplicação nem de
conformidade fiscal.
