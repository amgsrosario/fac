# Parecer independente — Ordem 13

Revisor independente, 30/11/2026: **favorável à aceitação demonstrativa** do commit `db1d25244c9da6a1ec0154f2a9c8be824ff8531d`, com os limites abaixo.

O revisor confirmou o delta de uma única inclusão na lista de clusters sintéticos; o SHA-256 do JAR `dca46b29b52da602c74ed60d4a1fcfd2735afd7ae5907b3fbc71670a37d2afee`; os resultados HTTP concorrentes e os dois testes MockMvc aprovados. Validou independentemente o XML descarregado `be3ccf62c2274f619099de9fbe73037654a3f770e1976c809290c729737beaf0` pelo XSD 1.1 e confirmou período, cinco vendas, um pagamento e os totais da reconciliação. Consultou ambos os clusters em leitura e confirmou contagens coincidentes, ligação FT DEMO26/10 → RC DEMO26/3, saldo zero e um recebimento FR de 123 EUR por cartão; o hash do backup coincide.

**Limites:** a segunda instância é PostgreSQL restaurado; não foi comprovado o arranque da aplicação contra ela, pelo que não se afirma recuperação completa da aplicação. O carregamento inicial foi retomado sem captura de evidência para o histórico sintético de Junho; períodos que contenham esses documentos podem ser recusados. A conclusão não aprova assinatura produtiva, certificação ou instalação comercial.
