import { test, expect, Page } from '@playwright/test';
async function receipts(page: Page, value: string | null = '2026-01-10') {
  await page.addInitScript(() => localStorage.setItem('fac.auth.session', JSON.stringify({token:'synthetic',type:'Bearer',codigo:'TESTE',nome:'Teste',papel:'ADMINISTRADOR',permissoes:['TESOURARIA_GERIR','DOCUMENTO_CONSULTAR']})));
  const receipt = {id:99,clienteId:1,tipoDocumentoId:'RC',tipoDocumentoCodigoFiscal:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',dataValor:value,moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]};
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname.replace('/api/','');
    const send=(body:unknown)=>route.fulfill({contentType:'application/json',body:JSON.stringify(body)});
    if(path==='dashboard/comercial') return send({documentosVencidos:{quantidade:0,valor:0},vendas:0,recebimentos:0,valorEmAberto:0,moedaId:'EUR',evolucao:[],clientesComMaiorSaldo:[]});
    if(path==='clientes') return send({content:[{id:1,codigo:1,nome:'Cliente Valor',nif:'509000001',moedaId:'EUR',mPagamentoId:'TFB',quantidadePendentes:1}],totalElements:1,totalPages:1});
    if(path==='pendentes/clientes/1/abertos') return send([{id:7,documentoComercialId:70,clienteId:1,tipoDocumentoId:'FT',numeroDocumento:7,serieDocumento:'A',valorDocumento:100,valorPendente:100,dataDocumento:'2026-01-10',dataVencimento:'2026-03-01',moedaId:'EUR'}]);
    if(path.startsWith('documentos-financeiros/pedidos/') && path.endsWith('/consultar')) return send({estado:'NAO_REGISTADO',recibo:null});
    if(path==='documentos-financeiros' && route.request().method()==='POST') return send({...receipt,...route.request().postDataJSON()});
    if(path==='documentos-financeiros/99') return send(receipt);
    if(path==='documentos-financeiros/resumos') return send({content:[receipt],totalElements:1,totalPages:1,number:0});
    if(path.includes('conta-corrente')) return send({content:[],totalElements:0,totalPages:0,number:0,totais:[]});
    const catalogues:Record<string,unknown[]>={'tipos-documento':[{id:'RC',descricao:'Recibo',areaGestao:3,codigoFiscal:'RC'}],series:[{serie:'A',tipoDocumentoId:'RC',nome:'Serie'}],mpagamentos:[{id:'TFB',nome:'Transferência'}]};
    return send({content:catalogues[path]??[],totalElements:(catalogues[path]??[]).length,totalPages:1,number:0});
  });
  await page.goto('/');
  await page.getByRole('button',{name:/Receber e consultar pendentes/}).click();
}
test('Data Valor option preserves explicit input',async({page})=>{
  await receipts(page);await page.getByRole('button',{name:'Novo recebimento',exact:true}).click();
  const toggle=page.getByRole('checkbox',{name:'Data valor diferente da data de emissão'});
  const value=page.getByLabel('Data Valor',{exact:true});const issue=page.getByLabel('Data de emissão',{exact:true});
  await expect(toggle).not.toBeChecked();await expect(value).toHaveCount(0);
  await issue.fill('2026-02-01');await toggle.check();await expect(value).toHaveValue('2026-02-01');
  await value.fill('2026-01-10');await issue.fill('2026-01-05');await expect(value).toHaveValue('2026-01-10');
  await expect(page.getByRole('alert')).toHaveText('Data Valor não pode ser posterior à emissão do recibo.');
  await toggle.uncheck();await expect(value).toHaveCount(0);await toggle.check();await expect(value).toHaveValue('2026-01-05');
});
for(const value of ['2026-01-10',null]) test(`issued receipt value date ${value}`,async({page})=>{
  await receipts(page,value);await page.getByText('RC A/1',{exact:true}).click();
  await expect(page.locator('dt').filter({hasText:/^Data Valor$/})).toBeVisible();
  await expect(page.getByText(value?'10/01/2026':'Não registada',{exact:true})).toBeVisible();
});

async function preparedReceipt(page: Page) {
  await receipts(page);
  await page.getByRole('button',{name:'Novo recebimento',exact:true}).click();
  await page.getByPlaceholder('Pesquisar cliente').fill('Cliente');
  await page.getByRole('option').filter({hasText:'Cliente Valor'}).click();
  await page.getByLabel('Data de emissão',{exact:true}).fill('2026-02-01');
  await page.getByLabel('Valor recebido',{exact:true}).fill('30');
  await page.getByLabel(/Valor a liquidar de/).fill('30');
  await expect(page.getByRole('combobox',{name:'Modo de pagamento',exact:true})).toHaveValue('TFB');
}
test('value date before the origin shows the exact rejection and disables emission',async({page})=>{
  await preparedReceipt(page);
  await page.getByRole('checkbox',{name:'Data valor diferente da data de emissão'}).check();
  await page.getByLabel('Data Valor',{exact:true}).fill('2026-01-09');
  await expect(page.getByRole('alert')).toHaveText('Data Valor não pode ser anterior à emissão de qualquer documento liquidado.');
  await expect(page.getByRole('button',{name:'Emitir recebimento',exact:true})).toBeDisabled();
});
for(const explicit of [false,true]) test(`POST contains effective value date: explicit=${explicit}`,async({page})=>{
  await preparedReceipt(page);
  if(explicit) {
    await page.getByRole('checkbox',{name:'Data valor diferente da data de emissão'}).check();
    await page.getByLabel('Data Valor',{exact:true}).fill('2026-01-15');
  }
  page.on('dialog',dialog=>dialog.accept());
  const posted=page.waitForRequest(req=>req.method()==='POST' && new URL(req.url()).pathname==='/api/documentos-financeiros');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  expect((await posted).postDataJSON()).toMatchObject({dataEmissao:'2026-02-01',dataValor:explicit?'2026-01-15':'2026-02-01',linhas:[{pendenteId:7,valorALiquidar:30}]});
});

test('lost receipt response is recovered with the same request identity',async({page})=>{
  await preparedReceipt(page);
  const ids:string[]=[];let committed=0;let recorded:unknown=null;
  await page.route('**/api/documentos-financeiros',async route=>{
    if(route.request().method()!=='POST') return route.fallback();
    const id=route.request().headers()['idempotency-key'];ids.push(id);
    if(!recorded){recorded=route.request().postDataJSON();committed++;return route.abort('failed');}
    expect(route.request().postDataJSON()).toEqual(recorded);
    return route.fulfill({contentType:'application/json',body:JSON.stringify({id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]})});
  });
  page.on('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByRole('button',{name:'Recuperar pedido de recibo'})).toBeVisible();
  await page.reload();
  await page.getByRole('button',{name:'Recuperar pedido de recibo'}).click();
  await expect(page.getByText('RC A/1 emitido por 30,00 EUR. Pendentes atualizados.')).toBeVisible();
  expect(ids).toHaveLength(2);expect(ids[0]).toBeTruthy();expect(ids[1]).toBe(ids[0]);expect(committed).toBe(1);
  await expect(page.getByRole('button',{name:'Recuperar pedido de recibo'})).toHaveCount(0);
});

test('definitive receipt refusal unlocks the form for correction',async({page})=>{
  await preparedReceipt(page);
  let requests=0;const ids:string[]=[];
  await page.route('**/api/documentos-financeiros',async route=>{
    if(route.request().method()!=='POST') return route.fallback();
    ids.push(route.request().headers()['idempotency-key']);requests++;
    if(requests===1)return route.fulfill({status:400,contentType:'application/json',body:JSON.stringify({message:'Dados do recibo recusados'})});
    return route.fulfill({contentType:'application/json',body:JSON.stringify({id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:20,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]})});
  });
  page.on('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('Dados do recibo recusados')).toBeVisible();
  await expect(page.getByRole('button',{name:'Recuperar pedido de recibo'})).toHaveCount(0);
  await page.getByLabel('Valor recebido',{exact:true}).fill('20');
  await page.getByLabel(/Valor a liquidar de/).fill('20');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('RC A/1 emitido por 20,00 EUR. Pendentes atualizados.')).toBeVisible();
  expect(ids).toHaveLength(2);expect(ids[0]).toBeTruthy();expect(ids[1]).not.toBe(ids[0]);
});

test('HTTP 409 presents refusal and permits correction without duplicating a receipt',async({page})=>{
  await preparedReceipt(page);
  const ids:string[]=[];let created=0;
  await page.route('**/api/documentos-financeiros',async route=>{
    if(route.request().method()!=='POST') return route.fallback();
    ids.push(route.request().headers()['idempotency-key']);
    if(ids.length===1)return route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({message:'Identificador de pedido já usado com outros dados ou utilizador'})});
    created++;return route.fulfill({contentType:'application/json',body:JSON.stringify({id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]})});
  });
  page.on('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('Identificador de pedido já usado com outros dados ou utilizador',{exact:true})).toBeVisible();
  await page.getByRole('button',{name:'Corrigir pedido recusado'}).click();
  await expect(page.getByLabel('Valor recebido',{exact:true})).toHaveValue('30');
  await expect(page.getByLabel(/Valor a liquidar de/)).toHaveValue('30');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('RC A/1 emitido por 30,00 EUR. Pendentes atualizados.')).toBeVisible();
  expect(ids).toHaveLength(2);expect(ids[1]).not.toBe(ids[0]);expect(created).toBe(1);
});

test('HTTP 409 after reload restores the saved receipt data',async({page})=>{
  await preparedReceipt(page);
  const ids:string[]=[];let created=0;
  await page.route('**/api/documentos-financeiros',async route=>{
    if(route.request().method()!=='POST') return route.fallback();
    ids.push(route.request().headers()['idempotency-key']);
    if(ids.length<=2)return route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({message:'Identificador de pedido já usado com outros dados ou utilizador'})});
    created++;return route.fulfill({contentType:'application/json',body:JSON.stringify({id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]})});
  });
  page.on('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByRole('button',{name:'Corrigir pedido recusado'})).toBeVisible();
  await page.reload();
  await page.getByRole('button',{name:'Recuperar pedido de recibo'}).click();
  await page.getByRole('button',{name:'Corrigir pedido recusado'}).click();
  await expect(page.getByLabel('Valor recebido',{exact:true})).toHaveValue('30');
  await expect(page.getByLabel(/Valor a liquidar de/)).toHaveValue('30');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('RC A/1 emitido por 30,00 EUR. Pendentes atualizados.')).toBeVisible();
  expect(ids[1]).toBe(ids[0]);expect(ids[2]).not.toBe(ids[0]);expect(created).toBe(1);
});

test('409 with an existing receipt requires identification and explicit confirmation',async({page})=>{
  await preparedReceipt(page);
  let posts=0;
  await page.route('**/api/documentos-financeiros',async route=>{
    if(route.request().method()!=='POST') return route.fallback();
    posts++; if(posts===1)return route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({message:'Chave já utilizada'})});
    return route.fulfill({contentType:'application/json',body:JSON.stringify({id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]})});
  });
  await page.route('**/api/documentos-financeiros/pedidos/*/consultar',route=>route.fulfill({contentType:'application/json',body:JSON.stringify({estado:'OUTRO_PEDIDO',recibo:{id:98,tipoDocumentoId:'RC',serie:'A',numeroDocumento:8,clienteId:1,dataEmissao:'2026-02-01',anulado:false,valorPagamentoLiquido:45,moedaId:'EUR'}})}));
  page.on('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText(/A chave pertence a RC A\/8/)).toBeVisible();
  await expect(page.getByRole('button',{name:'Corrigir pedido recusado'})).toBeDisabled();
  await page.getByRole('checkbox',{name:/Confirmei que este recibo não corresponde/}).check();
  await page.getByRole('button',{name:'Corrigir pedido recusado'}).click();
  await expect(page.getByLabel('Valor recebido',{exact:true})).toHaveValue('30');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('RC A/1 emitido por 30,00 EUR. Pendentes atualizados.')).toBeVisible();
  expect(posts).toBe(2);
});

test('409 for the same committed request displays the existing receipt without another emission',async({page})=>{
  await preparedReceipt(page);let posts=0;
  await page.route('**/api/documentos-financeiros',route=>{posts++;return route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({message:'Conflito'})});});
  await page.route('**/api/documentos-financeiros/pedidos/*/consultar',route=>route.fulfill({contentType:'application/json',body:JSON.stringify({estado:'CONFIRMADO',recibo:{id:99,clienteId:1,tipoDocumentoId:'RC',serie:'A',numeroDocumento:1,dataEmissao:'2026-02-01',moedaId:'EUR',valorPagamentoLiquido:30,mPagamentoId:'TFB',emissorId:'TESTE',anulado:false,linhas:[]}})}));
  page.on('dialog',dialog=>dialog.accept());await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText('RC A/1 emitido por 30,00 EUR. Pendentes atualizados.')).toBeVisible();expect(posts).toBe(1);
});

test('409 with an unverified owner keeps the request blocked',async({page})=>{
  await preparedReceipt(page);
  await page.route('**/api/documentos-financeiros',route=>route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({message:'Conflito'})}));
  await page.route('**/api/documentos-financeiros/pedidos/*/consultar',route=>route.fulfill({contentType:'application/json',body:JSON.stringify({estado:'INDETERMINADO',recibo:null})}));
  page.on('dialog',dialog=>dialog.accept());await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  await expect(page.getByText(/Não foi possível verificar o recibo/)).toBeVisible();
  await expect(page.getByRole('button',{name:'Corrigir pedido recusado'})).toHaveCount(0);
});

test('partial distribution requires confirmation of the excess on account',async({page})=>{
  await preparedReceipt(page);
  await page.getByLabel('Valor recebido',{exact:true}).fill('123');
  await page.getByLabel(/Valor a liquidar de/).fill('100');
  const dialogs:string[]=[];page.on('dialog',async dialog=>{dialogs.push(dialog.message());await dialog.accept();});
  const posted=page.waitForRequest(req=>req.method()==='POST' && new URL(req.url()).pathname==='/api/documentos-financeiros');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  expect((await posted).postDataJSON()).toMatchObject({valorRecebido:123,confirmadoPorConta:true,linhas:[{pendenteId:7,valorALiquidar:100}]});
  expect(dialogs.some(message=>message.includes('23,00'))).toBeTruthy();
});

test('receipt can be entirely on account with explicit confirmation',async({page})=>{
  await preparedReceipt(page);
  await page.getByLabel('Valor recebido',{exact:true}).fill('123');
  await page.getByLabel(/Valor a liquidar de/).fill('0');
  const dialogs:string[]=[];page.on('dialog',async dialog=>{dialogs.push(dialog.message());await dialog.accept();});
  const posted=page.waitForRequest(req=>req.method()==='POST' && new URL(req.url()).pathname==='/api/documentos-financeiros');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  expect((await posted).postDataJSON()).toMatchObject({valorRecebido:123,confirmadoPorConta:true,linhas:[]});
  expect(dialogs.some(message=>message.includes('123,00'))).toBeTruthy();
});

test('client without invoices can receive on account',async({page})=>{
  await receipts(page);
  await page.route('**/api/pendentes/clientes/1/abertos',route=>route.fulfill({contentType:'application/json',body:'[]'}));
  await page.getByRole('button',{name:'Novo recebimento',exact:true}).click();
  await page.getByPlaceholder('Pesquisar cliente').fill('Cliente');
  await page.getByRole('option').filter({hasText:'Cliente Valor'}).click();
  await page.getByLabel('Data de emissão',{exact:true}).fill('2026-02-01');
  await page.getByLabel('Valor recebido',{exact:true}).fill('123');
  page.on('dialog',dialog=>dialog.accept());
  const posted=page.waitForRequest(req=>req.method()==='POST' && new URL(req.url()).pathname==='/api/documentos-financeiros');
  await page.getByRole('button',{name:'Emitir recebimento',exact:true}).click();
  expect((await posted).postDataJSON()).toMatchObject({moedaId:'EUR',valorRecebido:123,confirmadoPorConta:true,linhas:[]});
});
