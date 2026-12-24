#!/usr/bin/env bash
# Sobe o jar com um banco novo, só para os testes do navegador. Não toca em dados/ nem no quarkus:dev.
set -euo pipefail

raiz="$(cd "$(dirname "$0")/../../../.." && pwd)"
jar="$raiz/target/quarkus-app/quarkus-run.jar"
[ -f "$jar" ] || { echo "Falta $jar. Rode antes: ./mvnw package -DskipTests" >&2; exit 1; }

# No Ubuntu, os programas do servidor ficam fora do PATH
for bin in /usr/lib/postgresql/*/bin; do
  [ -d "$bin" ] && PATH="$PATH:$bin"
done

pasta="$(mktemp -d -t logspec-e2e.XXXXXX)"
export LOGSPEC_DB_PASTA="$pasta/postgres" LOGSPEC_DB_PORTA="${E2E_PORTA_BANCO:-5434}"
export LOGSPEC_DB_URL="jdbc:postgresql://127.0.0.1:$LOGSPEC_DB_PORTA/logspec"
export LOGSPEC_DB_USUARIO=logspec LOGSPEC_DB_SENHA=logspec
servidor=

encerrar() {
  trap - EXIT INT TERM
  [ -z "$servidor" ] || { kill "$servidor" 2> /dev/null || true; wait "$servidor" 2> /dev/null || true; }
  "$raiz/banco-local.sh" parar > /dev/null 2>&1 || true
  rm -rf "$pasta"
}
trap encerrar EXIT
trap 'exit 0' INT TERM

"$raiz/banco-local.sh" iniciar
cd "$pasta"
java -Dquarkus.http.port="${E2E_PORTA:-8090}" -Dlogspec.arquivos="$pasta/arquivos" \
  -Dquarkus.http.body.uploads-directory="$pasta/envios" -jar "$jar" &
servidor=$!
wait "$servidor"
