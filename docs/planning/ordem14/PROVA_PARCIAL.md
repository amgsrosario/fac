# Ordem 14 — prova parcial de actualização da cópia histórica

**Estado em 30/11/2026: parcial; falta comprovar a base actualmente usada pela demo Ubuntu.** Por instrução do Executivo, o ensaio de Setembro é registado como prova parcial. A indisponibilidade de acesso ao EliteDesk impede identificar a base viva e obter a respectiva cópia consistente. O retorno ao legado após novas escritas, ponto 6 da Fatia 1d, permanece por demonstrar.

## Cópia ensaiada e proveniência

O ficheiro `fac_demo_fac_demo_2026-09-11_163127_407a99a-dirty.backup`, proveniente da pasta do projecto Ubuntu copiada para o ThinkPad, tem SHA-256 `13095f7e471079a4abcb3625e092d8eae0519df593a715811a7ef540aa12cc8e`, coincidente com os metadados. Estes indicam 11/09/2026, PostgreSQL 16.3, `407a99a-dirty` e validação OK. O arquivo é PostgreSQL custom e foi restaurado sem alterar o original. O checkout copiado estava em `161d6b59d91a21af4d8a37df124e43f8cf378d7f`, com alterações locais; não prova a revisão exacta das imagens em execução nem que o backup de Setembro corresponda aos dados da demo actual.

## Resultado aceite para esta amostra

O JAR da Ordem 13, commit `db1d25244c9da6a1ec0154f2a9c8be824ff8531d`, SHA-256 `dca46b29b52da602c74ed60d4a1fcfd2735afd7ae5907b3fbc71670a37d2afee`, arrancou sobre a cópia no cluster isolado `7713950638084780076`, base `fac_demo`. Flyway passou de **V11 para V39**, com 28 migrações aplicadas com sucesso. Assinatura e seed estavam desactivados; o guião de arranque posterior mantém Flyway desactivado e confirma o destino.

Antes e depois: 11 documentos comerciais, 2 financeiros, 2 linhas de ligação e 9 pendentes, todos em EUR. Totais sem excluir estados: documentos 16 120,9782 €, recebimentos 300,0000 € e pendentes 8 517,9232 €. Os retratos dos **campos seleccionados** são idênticos, SHA-256 `ff00173173bd2e2305b395de7fd14b9807fdf796c1717647b7a49104c91fdb24`; não demonstram igualdade de todas as tabelas ou ficheiros binários.

A consulta autenticada na porta **18202** abriu a FT DEMO26/6 e o PDF; o RC DEMO26/1 estava associado, com imputação de 200,00 € e saldo posterior da FT de 1 534,30 €. O saldo agregado do cliente de ensaio era 5 326,97 € antes e depois. A assinatura desactivada não transforma a aplicação em modo integralmente de leitura: a interface apresenta acções de anulação.

O revisor independente foi favorável ao **ensaio limitado da cópia de 11/09** e confirmou hashes, migrações, arranque, retratos seleccionados e consulta FT/RC/PDF. O resultado e os ficheiros de prova permanecem locais no ThinkPad em `ordem14-runtime/RESULTADO.md`, `migracao-arranque.log`, `antes.json`, `depois.json`, `consulta.log`, `pdf.log` e capturas; podem conter dados históricos e não são distribuídos neste registo.

## Impedimento e retoma

Em 30/11/2026, a ligação `ssh arosario@192.168.1.157` devolveu **`No route to host`**; a ligação `ssh arosario@100.80.142.85` devolveu **`Connection timed out`**. O impedimento é a indisponibilidade de acesso ao EliteDesk, não um erro observado na migração da cópia de Setembro.

Quando houver acesso autorizado: identificar em leitura contentor/volume/base efectivamente usados pela demo e respectivas versões e migrações; obter cópia consistente e identificar a sua proveniência; restaurar exclusivamente num novo destino isolado; repetir migração, reconciliação e consulta autenticada; submeter **apenas as novas evidências** a revisão independente. Preservar a instalação original e distinguir factos da base viva da prova anterior. Até lá, o ponto 2 permanece parcialmente demonstrado para a amostra de Setembro, sem declaração de sucesso para a base actual do Ubuntu. Não foi autorizada instalação comercial nem retorno ao legado.
