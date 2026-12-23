-- Migração inicial (V1). Datas do log em timestamp (hora local do equipamento); datas do sistema em timestamptz.
create table conjunto_regras (
  id uuid primary key,
  nome text not null unique,
  criado_em timestamptz not null default now()
);

-- Cada gravação cria uma versão nova. Versões nunca são alteradas.
create table versao_regras (
  id uuid primary key,
  conjunto_id uuid not null references conjunto_regras(id) on delete cascade,
  numero integer not null,
  regras jsonb not null,
  layout jsonb,
  comentario text,
  criado_em timestamptz not null default now(),
  unique (conjunto_id, numero)
);

create table analise (
  id uuid primary key,
  versao_regras_id uuid not null references versao_regras(id),
  situacao text not null check (situacao in ('NA_FILA','PROCESSANDO','CONCLUIDA','FALHOU')),
  data_referencia date not null,
  erro text,
  inicio_log timestamp,
  fim_log timestamp,
  relatorio jsonb,
  relatorio_descritivo text,
  criada_em timestamptz not null default now(),
  concluida_em timestamptz
);

create table arquivo_log (
  id uuid primary key,
  analise_id uuid not null references analise(id) on delete cascade,
  ordem integer not null,
  nome text not null,
  sha256 text not null,
  tamanho bigint not null,
  caminho text not null,
  unique (analise_id, ordem)
);

create table evento (
  id bigint generated always as identity primary key,
  analise_id uuid not null references analise(id) on delete cascade,
  arquivo_ordem integer not null,
  linha integer not null,
  quantidade_linhas integer not null default 1,
  ocorrido_em timestamp not null,
  host text not null,
  processo text not null,
  pid text,
  cabecalho_interno text,
  agrupamento text,
  regra text,
  categoria text not null,
  severidade text not null check (severidade in ('CRITICO','ERRO','AVISO','INFO')),
  repeticoes integer not null default 1,
  campos jsonb not null default '{}',
  mensagem text not null,
  texto text not null
);
create index evento_tempo on evento (analise_id, ocorrido_em, id);
create index evento_regra on evento (analise_id, regra);
create index evento_severidade on evento (analise_id, severidade);

create table falha_heartbeat (
  id bigint generated always as identity primary key,
  analise_id uuid not null references analise(id) on delete cascade,
  heartbeat text not null,
  tipo text not null check (tipo in ('interrupcao','atraso_no_inicio','nao_voltou','nunca_ocorreu')),
  chave jsonb not null,
  de timestamp not null,
  ate timestamp not null,
  ocorrencias_perdidas integer not null,
  log_sem_linhas boolean not null
);

create table rajada (
  id bigint generated always as identity primary key,
  analise_id uuid not null references analise(id) on delete cascade,
  rajada text not null,
  host text not null,
  regra text not null,
  campos jsonb not null,
  quantidade integer not null,
  de timestamp not null,
  ate timestamp not null
);

create table configuracao (
  chave text primary key,
  valor jsonb not null
);
