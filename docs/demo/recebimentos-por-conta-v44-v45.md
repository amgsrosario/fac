# Recebimentos por conta: sequência V44/V45 em demonstração

Esta sequência aplica-se apenas a cópias sintéticas identificadas. O histórico Flyway é preservado; não executar `repair`, `baseline` ou alterar os checksums. A actualização de bases existentes carece de autorização própria.

Para uma cópia em V45, verificar antes do arranque: identidade do cluster e base, ausência de falhas no histórico, V43 original com checksum `-1349831796`, V45 com checksum `-53037174` e, entre as versões 1 a 45, apenas a V44 em falta. Confirmar também que não existem objectos parciais da V44. Se qualquer condição falhar, parar e investigar. Nesta condição limitada, arrancar uma vez com `SPRING_FLYWAY_OUT_OF_ORDER=true` para aplicar a V44 original. Verificar que o checksum da V44 é `-232946835`, que foi a única migração aplicada e que o restante histórico não mudou. Em seguida, arrancar com a configuração normal, sem activar `outOfOrder`, e validar os dados financeiros.

Para uma cópia em V44 com V43 original, confirmar os checksums V43 e V44 e a ausência de falhas; arrancar normalmente e confirmar que a única migração aplicada é V45. Reconciliar documentos, recibos, linhas, aplicações e saldos antes e depois.

Uma base com a V43 revista tem checksum diferente e já contém a estrutura de encerramento da V45. A validação deve recusar o arranque; este procedimento não a actualiza. Definir e rever um percurso próprio antes de qualquer intervenção.

O exportador SAF-T demonstrativo mantém a recusa de recibos fora da cobertura. O tratamento dos recebimentos por conta aguarda orientação fiscal.
