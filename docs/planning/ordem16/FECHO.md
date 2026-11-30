# Ordem 16 — continuidade financeira no legado

Ensaio sintético na instalação isolada `http://127.0.0.1:18212`, base
`fac_demo`, cluster `7714017039594655788`, Flyway V39 e desactivado no arranque.
O legado permaneceu como única autoridade operacional. Candidata
`39a052dfe543006e7e51152ae9dc6369fe4bca4a`, baseada na versão da Ordem 13
`db1d25244c9da6a1ec0154f2a9c8be824ff8531d`; a única diferença de código
acrescenta o cluster autorizado à lista do assinador de demonstração. JAR
SHA-256 `c3eac9f2ba99d1e1b6a1a7d2097f44616662f8629055e49c32543b0fb0886b2d`.
O commit da candidata é de demonstração e não está integrado por este registo.

| Etapa observada | Documento e imputação | Saldo da FT |
| --- | --- | ---: |
| Emissão pela interface | FT DEMO26/11, EUR 123,00 | 123,00 € |
| Primeiro recebimento pela interface | RC DEMO26/4, EUR 50,00 | 73,00 € |
| Liquidação final pela interface | RC DEMO26/5, EUR 73,00 | 0,00 € |
| Anulação do segundo recibo pela interface | RC DEMO26/5 anulado; EUR 73,00 repostos | 73,00 € |
| Consulta posterior dos registos | RC DEMO26/6 emitido, EUR 73,00 imputados à FT DEMO26/11 | 0,00 € |

As imagens registam a [FT](evidencias/FT-emitido.png), o [primeiro recibo](evidencias/recibo-50.png),
o [segundo recibo](evidencias/recibo-73.png), a sua [anulação](evidencias/recibo-anulado.png)
e o [histórico e saldo após anulação](evidencias/saldo-historico.png). Depois,
a consulta em leitura à base confirmou as três linhas de imputação: RC /4 activo,
RC /5 anulado e RC /6 activo, todos ligados à mesma FT; o saldo actual é zero.
A imputação e o saldo histórico do RC /6 são 73,00 € e 0,00 €, respectivamente.
O recibo anulado permanece no histórico e não representa um recebimento activo.

A Administração confirmou nesta conversa que conseguiu entrar na candidata no
navegador. Essa mensagem comprova o acesso autenticado; não declara a repetição
integral do ensaio nem a aceitação funcional pela Administração.

O ponto 6 da Fatia 1d continua **por demonstrar**: esta prova foi realizada no
legado, sem transferência de autoridade ou novas escritas no novo núcleo. O
retorno ao legado após essas escritas permanece pendente de percurso suportado e
de decisão própria. As instalações anteriores foram preservadas.
