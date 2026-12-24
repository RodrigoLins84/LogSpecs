#!/usr/bin/env bash
# Banco só do logspec, em dados/postgres e na porta 5433, sem contêiner e sem root.
# Não toca no PostgreSQL do sistema. LOGSPEC_DB_PASTA e LOGSPEC_DB_PORTA mudam a pasta e a porta.
# Uso: ./banco-local.sh iniciar|parar|situacao
set -euo pipefail

raiz="$(cd "$(dirname "$0")" && pwd)"
dir="${LOGSPEC_DB_PASTA:-$raiz/dados/postgres}"
porta="${LOGSPEC_DB_PORTA:-5433}"

criar() {
  mkdir -p "$(dirname "$dir")"
  local senha
  senha="$(mktemp)"
  trap 'rm -f "$senha"' RETURN
  echo logspec > "$senha"
  initdb -D "$dir" -U logspec --pwfile="$senha" -A scram-sha-256 \
    -E UTF8 --locale=C.UTF-8 > /dev/null
}

case "${1:-}" in
  iniciar)
    [ -f "$dir/PG_VERSION" ] || criar
    if ! pg_ctl -D "$dir" status > /dev/null; then
      pg_ctl -D "$dir" -w -l "$dir.log" \
        -o "-p $porta -c listen_addresses=127.0.0.1 -c unix_socket_directories=''" start > /dev/null
    fi
    export PGPASSWORD=logspec
    con=(psql -h 127.0.0.1 -p "$porta" -U logspec -d postgres -v ON_ERROR_STOP=1 -tAq)
    existe="$("${con[@]}" -c "select 1 from pg_database where datname = 'logspec'")"
    [ "$existe" = 1 ] || "${con[@]}" -c "create database logspec"
    echo "Banco pronto em 127.0.0.1:$porta"
    ;;
  parar) pg_ctl -D "$dir" -m fast stop ;;
  situacao) pg_ctl -D "$dir" status ;;
  *) echo "Uso: $0 iniciar|parar|situacao" >&2; exit 2 ;;
esac
