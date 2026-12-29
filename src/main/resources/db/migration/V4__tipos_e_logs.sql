-- Log contínuo: que máquinas têm log e que regras valem para cada tipo (docs/09-log-continuo.md).
create table tipo_log (
  id uuid primary key,
  nome text not null unique,
  descricao text,
  conjunto_id uuid not null references conjunto_regras(id),
  criado_em timestamptz not null default now()
);

create table log_maquina (
  id uuid primary key,
  maquina text not null,
  -- Distingue máquinas com o mesmo nome e o mesmo arquivo: syslog_atanasio, syslog_patioestacao.
  nome text not null,
  -- Do arquivo na máquina. Só serve para montar a configuração do enviador.
  caminho text not null,
  tipo_id uuid not null references tipo_log(id),
  -- A chave em si nunca é gravada.
  chave_sha256 text not null unique,
  marcador jsonb,
  ultimo_recebimento timestamptz,
  criado_em timestamptz not null default now(),
  unique (maquina, nome)
);
