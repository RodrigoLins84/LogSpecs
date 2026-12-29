-- Log contínuo: as linhas recebidas das máquinas e os eventos que as regras acharem nelas (docs/09-log-continuo.md).

-- As linhas de um evento são as de linha_log que apontam para ele, por isso não há cópia do texto aqui.
create table evento_continuo (
  id bigint generated always as identity primary key,
  log_id uuid not null references log_maquina(id) on delete cascade,
  versao_regras_id uuid not null references versao_regras(id),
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
  mensagem text not null
);
create index evento_continuo_tempo on evento_continuo (log_id, ocorrido_em, id);

create table linha_log (
  log_id uuid not null references log_maquina(id) on delete cascade,
  -- Ordem de chegada, a partir de 1.
  numero bigint not null,
  -- Local da máquina, já com o ano. Decidido na recepção, não muda depois.
  horario timestamp not null,
  -- Linha original, com o cabeçalho e as cores.
  texto text not null,
  situacao text not null check (situacao in ('NAO_PROCESSADA','PROCESSADA','SEM_REGRA')),
  evento_id bigint references evento_continuo(id) on delete set null,
  primary key (log_id, numero)
);
create index linha_periodo on linha_log (log_id, horario, numero);
create index linha_pendente on linha_log (log_id, numero) where situacao = 'NAO_PROCESSADA';
create index linha_evento on linha_log (evento_id);
