#!/usr/bin/env bash
# Cópia de segurança do banco e dos arquivos enviados, em um arquivo só, e a restauração em um banco vazio.
# Uso: ./copia-de-seguranca.sh criar [PASTA]        (padrão: dados/copias)
#      ./copia-de-seguranca.sh restaurar ARQUIVO
# Usa as mesmas variáveis do aplicativo: LOGSPEC_DB_URL, LOGSPEC_DB_USUARIO, LOGSPEC_DB_SENHA e LOGSPEC_ARQUIVOS.
# Sem LOGSPEC_DB_URL, vale o banco do ./banco-local.sh. A cópia tem os logs inteiros: guarde-a como guarda os logs.
set -euo pipefail
umask 077

raiz="$(cd "$(dirname "$0")" && pwd)"
url="${LOGSPEC_DB_URL:-jdbc:postgresql://127.0.0.1:${LOGSPEC_DB_PORTA:-5433}/logspec}"
banco="${url#jdbc:}"
export PGUSER="${LOGSPEC_DB_USUARIO:-logspec}" PGPASSWORD="${LOGSPEC_DB_SENHA:-logspec}"
arquivos="${LOGSPEC_ARQUIVOS:-$raiz/dados/arquivos}"

# No Ubuntu, a versão do PATH pode ser mais antiga que a do servidor
for bin in /usr/lib/postgresql/*/bin; do
  [ -d "$bin" ] && PATH="$bin:$PATH"
done

falhar() {
  echo "$1" >&2
  exit 1
}

consultar() {
  psql -X -d "$banco" -v ON_ERROR_STOP=1 -tA -c "$1"
}

temporaria=
incompleta=
limpar() {
  [ -z "$temporaria" ] || rm -rf "$temporaria"
  [ -z "$incompleta" ] || rm -f "$incompleta"
}
trap limpar EXIT

criar() {
  local destino="${1:-$raiz/dados/copias}"
  mkdir -p "$destino"
  destino="$(cd "$destino" && pwd)"
  local copia
  copia="$destino/logspec-$(date +%Y%m%d-%H%M%S).tar"
  [ ! -e "$copia" ] || falhar "Já existe $copia"
  # No disco do destino: /tmp pode ficar na memória
  temporaria="$(mktemp -d "$destino/.copia.XXXXXX")"
  mkdir "$temporaria/arquivos"
  # Antes e depois do banco: assim nenhuma análise copiada fica sem o arquivo dela, mesmo com o aplicativo em uso.
  copiar_arquivos
  pg_dump -d "$banco" -Fc --no-owner --no-privileges -f "$temporaria/banco.dump"
  copiar_arquivos
  incompleta="$copia.incompleta"
  tar -C "$temporaria" -cf "$incompleta" banco.dump arquivos
  mv -n "$incompleta" "$copia"
  incompleta=
  echo "Cópia criada: $copia ($(du -h "$copia" | cut -f1))"
}

copiar_arquivos() {
  [ -d "$arquivos" ] || return 0
  # Um arquivo apagado agora só faz falta se a análise dele ainda estiver no banco, e então a volta seguinte não a vê.
  find "$arquivos" -maxdepth 1 -type f -print0 | while IFS= read -r -d '' arquivo; do
    [ -e "$temporaria/arquivos/${arquivo##*/}" ] || cp "$arquivo" "$temporaria/arquivos/" 2> /dev/null \
      || [ ! -e "$arquivo" ] || falhar "Não consegui copiar $arquivo"
  done
}

restaurar() {
  local copia="$1"
  [ -f "$copia" ] || falhar "Não achei o arquivo $copia"
  local tabelas
  tabelas="$(consultar "select count(*) from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where n.nspname not in ('pg_catalog', 'information_schema') and n.nspname not like 'pg\\_%'")"
  [ "$tabelas" = 0 ] || falhar "O banco não está vazio, e nada foi mudado. Restaure em um banco novo: veja o README.md"
  mkdir -p "$arquivos"
  [ -z "$(ls -A "$arquivos")" ] || falhar "A pasta $arquivos não está vazia, e nada foi mudado"
  temporaria="$(mktemp -d "$arquivos/../.restauracao.XXXXXX")"
  tar -C "$temporaria" --no-same-owner -xf "$copia" banco.dump arquivos \
    || falhar "O arquivo $copia não é uma cópia de segurança do logspec, ou está danificado"
  # Tudo ou nada
  pg_restore -d "$banco" --single-transaction --exit-on-error --no-owner --no-privileges "$temporaria/banco.dump"
  find "$temporaria/arquivos" -maxdepth 1 -type f -exec mv -n -t "$arquivos" {} +
  consultar "analyze" > /dev/null
  echo "Cópia restaurada: $(consultar "select (select count(*) from conjunto_regras) || ' conjuntos de regras, '
    || (select count(*) from analise) || ' análises e ' || (select count(*) from log_maquina) || ' logs'")"
}

case "${1:-}" in
  criar) criar "${2:-}" ;;
  restaurar) [ $# = 2 ] || falhar "Uso: $0 restaurar ARQUIVO"; restaurar "$2" ;;
  *) echo "Uso: $0 criar [PASTA] | restaurar ARQUIVO" >&2; exit 2 ;;
esac
