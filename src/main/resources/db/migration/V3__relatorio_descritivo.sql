-- Quem escreveu analise.relatorio_descritivo, quando, e se o modelo parou antes de terminar.
alter table analise add column relatorio_descritivo_modelo text;
alter table analise add column relatorio_descritivo_em timestamptz;
alter table analise add column relatorio_descritivo_cortado boolean not null default false;
