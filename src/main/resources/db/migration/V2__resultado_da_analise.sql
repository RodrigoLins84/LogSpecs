-- Relatório em texto: tem frases que não estão no JSON, então é gravado ao fim da análise (D30).
alter table analise add column relatorio_texto text;

-- json guarda a ordem das chaves, que nas distribuições vai do valor mais comum para o menos comum. O jsonb a perde.
alter table analise alter column relatorio type json using relatorio::json;

-- Número de cada linha de "texto". Um grupo pode ter linhas de outros programas no meio.
alter table evento add column linhas integer[] not null default '{}';

-- Um intervalo muito curto em um log de meses passa do limite de integer.
alter table falha_heartbeat alter column ocorrencias_perdidas type bigint;

-- A fila é a própria tabela: a mais antiga em NA_FILA é a próxima.
create index analise_fila on analise (criada_em, id) where situacao = 'NA_FILA';
