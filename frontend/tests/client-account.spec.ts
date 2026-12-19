import { test, expect } from '@playwright/test';

test('cliente com facturas abertas e liquidadas apresenta imputações e distingue anulação', async ({page}) => {
  await page.addInitScript(() => localStorage.setItem('fac.auth.session', JSON.stringify({token:'synthetic',type:'Bearer',codigo:'TESTE',nome:'Teste',papel:'ADMINISTRADOR',permissoes:['TESOURARIA_GERIR','DOCUMENTO_CONSULTAR']})));
  const pendente={id:1,documentoComercialId:7,clienteId:11,tipoDocumentoId:'FT',numeroDocumento:7,serieDocumento:'A',valorDocumento:123,valorPendente:73,dataDocumento:'2026-01-01',dataVencimento:'2026-02-01',moedaId:'EUR'};
  await page.route('**/api/**', async route => {
    const path=new URL(route.request().url()).pathname.replace('/api/','');
    const send=(data:unknown)=>route.fulfill({contentType:'application/json',body:JSON.stringify(data)});
    if(path==='dashboard/comercial') return send({documentosVencidos:{quantidade:0,valor:0},vendas:0,recebimentos:0,valorEmAberto:0,moedaId:'EUR',evolucao:[],clientesComMaiorSaldo:[]});
    if(path==='pendentes/conta-corrente/clientes/11/diagnostico') return send({clienteId:11,clienteNome:'Cliente Sintético',totais:[{moedaId:'EUR',valorPendente:73,creditoDisponivel:13,saldoLiquido:60}],alertas:[],documentos:[{pendenteId:1,tipoDocumentoId:'FT',serie:'A',numeroDocumento:7,estado:'PARCIAL',moedaId:'EUR',valorDocumento:123,valorPendente:73,movimentos:[{documentoFinanceiroId:3,tipoDocumentoId:'RC',serie:'A',numeroDocumento:3,dataEmissao:'2026-01-20',anulado:false,valorALiquidar:50,valorLiquido:45,descontoValor:5},{documentoFinanceiroId:4,tipoDocumentoId:'RC',serie:'A',numeroDocumento:4,dataEmissao:'2026-01-21',anulado:true,valorALiquidar:73,valorLiquido:73,descontoValor:0}]},{pendenteId:2,tipoDocumentoId:'FT',serie:'A',numeroDocumento:8,estado:'LIQUIDADO',moedaId:'EUR',valorDocumento:20,valorPendente:0,movimentos:[]}]});
    if(path==='pendentes/conta-corrente') return send({content:[pendente],totalElements:1,totalPages:1,totais:[{moedaId:'EUR',quantidade:1,quantidadeAbertos:1,valorDocumento:123,valorPendente:73}]});
    if(path==='documentos-financeiros/3') return send({id:3,clienteId:11,tipoDocumentoId:'RC',tipoDocumentoCodigoFiscal:'RC',serie:'A',numeroDocumento:3,dataEmissao:'2026-01-20',moedaId:'EUR',valorPagamentoLiquido:50,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]});
    return send({content:[],totalElements:0,totalPages:0,number:0});
  });
  await page.goto('/');
  await page.getByRole('button',{name:/Receber e consultar pendentes/}).click();
  await page.getByRole('button',{name:'Ver cliente 11'}).click();
  const account=page.getByRole('region',{name:'Conta do cliente'});
  await expect(account.getByRole('heading',{name:'Facturas a receber do cliente Cliente Sintético'})).toBeVisible();
  await expect(account).toContainText('Total em dívida: 73,00 EUR');
  await expect(account).toContainText('Crédito disponível: 13,00 EUR');
  await expect(account).toContainText('Saldo líquido: 60,00 EUR');
  await expect(account).toContainText('FT A/7 — PARCIAL');
  await expect(account).toContainText('FT A/8 — LIQUIDADO');
  await expect(account).toContainText('Anulado — Imputado à dívida: 73,00 EUR — Recebido: 73,00 EUR');
  await expect(account).toContainText('Activo — Imputado à dívida: 50,00 EUR — Recebido: 45,00 EUR — Desconto: 5,00 EUR');
  await account.getByRole('button',{name:'RC A/3'}).click();
  await expect(page.getByRole('heading',{name:'RC A/3'})).toBeVisible();
});
