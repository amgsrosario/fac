-- Dados minimos de demonstracao do FAC.
--
-- Objetivo:
-- preparar a base para simular um ciclo real por API:
-- Cliente -> Artigo -> Documento Comercial -> Linha -> Emissao -> Pendente.
--
-- Este ficheiro e intencionalmente pequeno.
-- Nao cria documentos diretamente, porque isso deve passar pelos Services
-- para validar regras de negocio, numeracao, totais e pendentes.

-- Catalogos base
insert into pais (id, nome)
values ('PT', 'Portugal')
on conflict (id) do update set nome = excluded.nome;

insert into moeda (id, nome, vcompra, vvenda, simbolo, ndecimais, ciso)
values ('EUR', 'Euro', 1, 1, 'EUR', 2, '978')
on conflict (id) do update set
    nome = excluded.nome,
    vcompra = excluded.vcompra,
    vvenda = excluded.vvenda,
    simbolo = excluded.simbolo,
    ndecimais = excluded.ndecimais,
    ciso = excluded.ciso;

insert into tipotaxaiva (id, descricao, inativo)
values
    ('ISENTA', 'Isenta', false),
    ('REDUZIDA', 'Reduzida', false),
    ('INTERMEDIA', 'Intermedia', false),
    ('NORMAL', 'Normal', false)
on conflict (id) do update set
    descricao = excluded.descricao,
    inativo = excluded.inativo;

insert into riva (id, nome)
values ('CON', 'Continente')
on conflict (id) do update set nome = excluded.nome;

insert into riva_taxa (id_riva, id_tipo_taxa_iva, valor)
values
    ('CON', 'ISENTA', 0.00),
    ('CON', 'REDUZIDA', 6.00),
    ('CON', 'INTERMEDIA', 13.00),
    ('CON', 'NORMAL', 23.00)
on conflict (id_riva, id_tipo_taxa_iva) do update set valor = excluded.valor;

insert into ppagamento (id, nome, dias)
values ('P30', '30 dias', 30)
on conflict (id) do update set
    nome = excluded.nome,
    dias = excluded.dias;

insert into mpagamento (id, nome)
values ('TFB', 'Transferencia bancaria')
on conflict (id) do update set nome = excluded.nome;

insert into transporte (id, nome)
values ('001', 'Sem transporte')
on conflict (id) do update set nome = excluded.nome;

-- Referências mínimas usadas pelo cenário, conferidas em
-- data/reference/codigos_postais_portugal.csv. Não inferir nem substituir históricos.
insert into codpostal (id,nome) values ('7000-000','Évora'),('3750-099','Águeda'),('1050-000','Lisboa')
on conflict (id) do nothing;

-- Empresa proprietaria
insert into empresa (
    id,
    nome,
    nif,
    morada,
    morada1,
    id_codpostal,
    localidade,
    id_pais,
    id_freguesia,
    capital_social,
    matricula_registo_comercial,
    cae,
    descricao_cae,
    email,
    web,
    nome_comercial,
    telefone,
    iban,
    bic_swift,
    texto_rodape,
    observacoes_legais,
    observacoes_comerciais_default,
    logo,
    logo_media_type,
    logo_nome_interno
)
values (
    1,
    'Meridiana Demo, Lda.',
    '599000007',
    'Avenida da República, Edifício Meridiana',
    null,
    '1050-000',
    'Lisboa',
    'PT',
    null,
    25000.00,
    'Registo Comercial de Lisboa',
    '46390',
    'Distribuição e comércio de produtos alimentares e bebidas',
    'geral@meridiana.demo',
    null,
    'Meridiana Demo',
    null,
    null,
    null,
    'Documento emitido por sistema de faturacao FAC Demo Partner Edition.',
    'Empresa fictícia para demonstração comercial. CAE secundário 47112; clientes: empresas e particulares.',
    'Obrigado pela preferencia.',
    null,
    null,
    null
)
on conflict (id) do nothing;

insert into parametros_aplicacao (id, atraso_carga_minutos, decimais_quantidade, decimais_valor)
values (1, 10, 3, 2)
on conflict (id) do update set
    atraso_carga_minutos = excluded.atraso_carga_minutos,
    decimais_quantidade = excluded.decimais_quantidade,
    decimais_valor = excluded.decimais_valor;

-- Documentos e series
insert into tipodocumento (
    id,
    descricao,
    modelo_emissao1,
    modelo_emissao2,
    modelo_emissao3,
    modelo_emissao4,
    area_gestao,
    entidade,
    sinal_contabilistico,
    liquidacao_imediata
)
values
    ('FT', 'Fatura', null, null, null, null, 2, 1, 1, false),
    ('RC', 'Recibo', null, null, null, null, 3, 1, 2, true)
on conflict (id) do update set
    descricao = excluded.descricao,
    modelo_emissao1 = excluded.modelo_emissao1,
    modelo_emissao2 = excluded.modelo_emissao2,
    modelo_emissao3 = excluded.modelo_emissao3,
    modelo_emissao4 = excluded.modelo_emissao4,
    area_gestao = excluded.area_gestao,
    entidade = excluded.entidade,
    sinal_contabilistico = excluded.sinal_contabilistico,
    liquidacao_imediata = excluded.liquidacao_imediata;

insert into serie (id_tipo_documento, serie, nome, codigo_at, data_codigo_at, numerador)
values
    ('FT', 'DEMO26', 'Serie demonstracao FT 2026', 'DEMO-FT', '2026-01-01', 0),
    ('RC', 'DEMO26', 'Serie demonstracao RC 2026', 'DEMO-RC', '2026-01-01', 0)
on conflict (id_tipo_documento, serie) do update set
    nome = excluded.nome,
    codigo_at = excluded.codigo_at,
    data_codigo_at = excluded.data_codigo_at;

-- Utilizador temporario para emissao enquanto a seguranca esta desativada.
-- Password meramente demonstrativa; nao usar em producao.
insert into utilizador (codigo, nome, email, password_hash, inativo)
values (
    'DEMO',
    'Utilizador Demo',
    'utilizador@fac.demo',
    '$2a$10$Ig5Tm6ex2e27iy2z2InRqOqIa0pQmTF0ZIQySWuR5CmMiYP3LxkEy',
    false
)
on conflict (codigo) do update set
    nome = excluded.nome,
    email = excluded.email,
    password_hash = excluded.password_hash,
    inativo = excluded.inativo;

-- Estrutura comercial minima
insert into familia (id, descricao)
values (1001, 'Servicos')
on conflict (id) do update set descricao = excluded.descricao;

insert into artigo (
    codigo,
    abreviatura,
    codigo_identificacao,
    descricao,
    tipo_artigo,
    unidade,
    id_familia,
    peso,
    id_iva_compra,
    id_iva_venda,
    pvp,
    inativo,
    retencao,
    observacoes
)
values (
    'SERVHORA',
    'HORA',
    null,
    'Servico tecnico por hora',
    'SERVICO',
    'H',
    1001,
    0.000,
    'NORMAL',
    'NORMAL',
    50.000000,
    false,
    false,
    'Artigo demo para simular faturacao de servicos'
)
on conflict (codigo) do update set
    abreviatura = excluded.abreviatura,
    codigo_identificacao = excluded.codigo_identificacao,
    descricao = excluded.descricao,
    tipo_artigo = excluded.tipo_artigo,
    unidade = excluded.unidade,
    id_familia = excluded.id_familia,
    peso = excluded.peso,
    id_iva_compra = excluded.id_iva_compra,
    id_iva_venda = excluded.id_iva_venda,
    pvp = excluded.pvp,
    inativo = excluded.inativo,
    retencao = excluded.retencao,
    observacoes = excluded.observacoes;

insert into armazem (
    id,
    nome,
    morada,
    morada1,
    id_codpostal,
    localidade,
    id_pais,
    id_freguesia
)
values (
    '001',
    'Sede',
    'Rua da Empresa, 1',
    null,
    '3750-099',
    'Agueda',
    'PT',
    null
)
on conflict (id) do update set
    nome = excluded.nome,
    morada = excluded.morada,
    morada1 = excluded.morada1,
    id_codpostal = excluded.id_codpostal,
    localidade = excluded.localidade,
    id_pais = excluded.id_pais,
    id_freguesia = excluded.id_freguesia;

insert into cliente (
    id,
    nome,
    morada,
    morada1,
    localidade,
    id_codpostal,
    id_pais,
    nif,
    id_moeda,
    tel,
    tm,
    email,
    email1,
    id_mpagamento,
    id_ppagamento,
    id_riva,
    tspiva,
    iban,
    retencao,
    id_transporte,
    inativo,
    observacoes
)
values (
    '001',
    'Cliente Demonstracao Lda',
    'Rua do Cliente, 10',
    null,
    'Agueda',
    '3750-099',
    'PT',
    '509999990',
    'EUR',
    null,
    null,
    'cliente@fac.demo',
    null,
    'TFB',
    'P30',
    'CON',
    null,
    null,
    false,
    '001',
    false,
    'Cliente demo para simular documentos comerciais'
)
on conflict (id) do update set
    nome = excluded.nome,
    morada = excluded.morada,
    morada1 = excluded.morada1,
    localidade = excluded.localidade,
    id_codpostal = excluded.id_codpostal,
    id_pais = excluded.id_pais,
    nif = excluded.nif,
    id_moeda = excluded.id_moeda,
    tel = excluded.tel,
    tm = excluded.tm,
    email = excluded.email,
    email1 = excluded.email1,
    id_mpagamento = excluded.id_mpagamento,
    id_ppagamento = excluded.id_ppagamento,
    id_riva = excluded.id_riva,
    tspiva = excluded.tspiva,
    iban = excluded.iban,
    retencao = excluded.retencao,
    id_transporte = excluded.id_transporte,
    inativo = excluded.inativo,
    observacoes = excluded.observacoes;

update armazem set nome='Armazém Meridiana Demo', morada='Avenida da República, Edifício Meridiana', id_codpostal='1050-000', localidade='Lisboa' where id='001';

insert into familia (id, descricao) values (1002,'Azeites'),(1003,'Vinhos'),(1004,'Cabazes e servicos') on conflict (id) do update set descricao=excluded.descricao;
insert into artigo (codigo,abreviatura,codigo_identificacao,descricao,tipo_artigo,unidade,id_familia,peso,id_iva_compra,id_iva_venda,pvp,inativo,retencao,observacoes) values
('AZ075','AZ075',null,'Azeite Virgem Extra 0,75 L','ARTIGO','UN',1002,0.750,'REDUZIDA','REDUZIDA',12.500000,false,false,'Azeite virgem extra: taxa reduzida no Continente.'),
('AZ5L','AZ5L',null,'Azeite Virgem Extra 5 L','ARTIGO','UN',1002,5.000,'REDUZIDA','REDUZIDA',54.900000,false,false,'Azeite virgem extra: taxa reduzida no Continente.'),
('VTRES','VTRES',null,'Vinho Tinto Reserva','ARTIGO','UN',1003,0.750,'INTERMEDIA','INTERMEDIA',18.900000,false,false,'Vinho comum tranquilo, sem gás e não fortificado; taxa intermédia no Continente.'),
('VBREG','VBREG',null,'Vinho Branco Regional','ARTIGO','UN',1003,0.750,'INTERMEDIA','INTERMEDIA',11.900000,false,false,'Vinho comum tranquilo, sem gás e não fortificado; taxa intermédia no Continente.'),
('CABAZ','CABAZ',null,'Caixa Presente Alentejana','ARTIGO','UN',1004,2.000,'INTERMEDIA','INTERMEDIA',39.900000,false,false,'Cabaz de bens a 6% e 13%; embalagem de valor muito reduzido. Taxa do conjunto: 13%.'),
('PREPCAB','PREP',null,'Servico de Preparacao de Cabaz','SERVICO','UN',1004,0.000,'NORMAL','NORMAL',7.500000,false,false,'Serviço autónomo de preparação de cabaz, tributado no Continente.'),
('TRNAC','TRNAC',null,'Transporte Nacional','SERVICO','UN',1004,0.000,'NORMAL','NORMAL',15.000000,false,false,'Serviço autónomo de transporte nacional de bens, tributado no Continente.'),
('TRINT','TRINT',null,'Transporte Intracomunitario','SERVICO','UN',1004,0.000,'NORMAL','NORMAL',35.000000,true,false,'Inactivo: transporte intracomunitário B2B requer validação fiscal e suporte específico')
on conflict (codigo) do update set descricao=excluded.descricao,tipo_artigo=excluded.tipo_artigo,pvp=excluded.pvp,id_iva_venda=excluded.id_iva_venda,inativo=excluded.inativo;

insert into cliente (id,nome,morada,morada1,localidade,id_codpostal,id_pais,nif,id_moeda,tel,tm,email,email1,id_mpagamento,id_ppagamento,id_riva,tspiva,iban,retencao,id_transporte,inativo,observacoes) values
(1101,'Mercearia Campo Dourado, Lda.','Rua do Mercado Demo, 8',null,'Evora Demo','7000-000','PT','599100011','EUR',null,null,'compras@campo-dourado.demo',null,'TFB','P30','CON',null,null,false,'001',false,'Cliente empresarial nacional ficticio'),
(1102,'Sabores de Evora, Lda.','Rua do Olival Demo, 21',null,'Evora Demo','7000-000','PT','599100045','EUR',null,null,'compras@sabores-evora.demo',null,'TFB','P30','CON',null,null,false,'001',false,'Cliente empresarial nacional ficticio'),
(1103,'Consumidor Final Demo','Praca Central Demo, 3',null,'Evora Demo','7000-000','PT','999999990','EUR',null,null,null,null,'TFB','P30','CON',null,null,false,'001',false,'Consumidor final ficticio'),
(1104,'Casa dos Sabores do Sul, Lda.','Rua das Adegas Demo, 17',null,'Evora Demo','7000-000','PT','599100029','EUR',null,null,'financeiro@casa-sabores.demo',null,'TFB','P30','CON',null,null,false,'001',false,'Cliente com varios movimentos para extrato'),
(1105,'Cliente Documento Anulado, Lda.','Travessa do Montado Demo, 5',null,'Evora Demo','7000-000','PT','599100037','EUR',null,null,'arquivo@cliente-anulado.demo',null,'TFB','P30','CON',null,null,false,'001',false,'Cliente reservado ao documento anulado')
on conflict (id) do update set nome=excluded.nome,morada=excluded.morada,localidade=excluded.localidade,id_codpostal=excluded.id_codpostal,id_pais=excluded.id_pais,nif=excluded.nif,email=excluded.email,inativo=false,observacoes=excluded.observacoes;

-- O cenário comercial consolidado usa exatamente os cinco clientes e oito artigos acima.
delete from cliente where id = '001';
delete from artigo where codigo = 'SERVHORA';

-- IDs uteis para a simulacao por API:
--
-- Empresa: 1
-- Utilizador emissor: DEMO
-- Cliente: 1001
-- Artigo: SERVHORA
-- Armazem: 001
-- Tipo documento comercial: FT
-- Tipo documento financeiro: RC
-- Serie: 2026
-- Moeda: EUR
-- Regime IVA: CON
-- Prazo pagamento: P30
-- Modo pagamento: TFB
-- Transporte: 001
