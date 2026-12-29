#!/usr/bin/env bash
# Sincroniza a branch main com o GitHub, depois de procurar dados sensíveis em tudo o que seria enviado.
#
#   ./sincronizar-github.sh TOKEN USUARIO/REPOSITORIO   na primeira vez
#   ./sincronizar-github.sh TOKEN                       depois
#   ./sincronizar-github.sh                             pergunta o token, que não fica no histórico do terminal
#
# Com --publico, aceita um repositório público. Nunca força o envio nem grava o token.
set -euo pipefail
cd "$(dirname "$0")"

falhar() { echo "Erro: $*" >&2; exit 1; }

publico=nao
argumentos=()
for a in "$@"; do
  case "$a" in
    --publico) publico=sim ;;
    -h|--help) sed -n '2,8s/^# \{0,1\}//p' "$0"; exit 0 ;;
    -*) falhar "opção desconhecida: $a" ;;
    *) argumentos+=("$a") ;;
  esac
done
token="${argumentos[0]:-}"
repositorio="${argumentos[1]:-}"

if [ -z "$token" ]; then
  read -rsp "Token do GitHub: " token; echo
fi
[[ "$token" =~ ^[A-Za-z0-9_]+$ ]] || falhar "o token está vazio ou tem caracteres inválidos"

if [ -z "$repositorio" ]; then
  origem="$(git config --get remote.origin.url 2>/dev/null)" \
    || falhar "na primeira vez, informe o repositório: ./sincronizar-github.sh TOKEN USUARIO/REPOSITORIO"
  [[ "$origem" == https://github.com/* ]] || falhar "o remoto origin não é https://github.com/"
  repositorio="${origem#https://github.com/}"
  repositorio="${repositorio%.git}"
fi
[[ "$repositorio" =~ ^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$ ]] || falhar "repositório inválido: use USUARIO/REPOSITORIO"
url="https://github.com/$repositorio.git"

[ "$(git branch --show-current)" = main ] || falhar "mude para a branch main"
[ -z "$(git status --porcelain)" ] || falhar "há mudanças sem commit. Faça o commit ou descarte-as antes"

# --- Dados sensíveis -------------------------------------------------------------------------------------------
# Confere a branch inteira, e não só a versão atual: o que já foi apagado continua no histórico.
achados=0
acusar() { echo "  $*" >&2; achados=1; }

echo "Procurando dados sensíveis no histórico..."
arquivos="$(git log --format= --name-only --no-renames main | sort -u)"
proibidos="$(grep -E '(^|/)(\.env(\..*)?|id_(rsa|ed25519|ecdsa)|.*\.(pem|key|p12|pfx|jks|dump|bundle|estado))$|^dados/|^examples/syslog$|^\.termos-sensiveis$' <<<"$arquivos" || true)"
[ -z "$proibidos" ] || while read -r f; do acusar "arquivo que não pode ser enviado: $f"; done <<<"$proibidos"

historico="$(mktemp)"
trap 'rm -f "$historico"' EXIT
git log -p --text --no-ext-diff --no-textconv --format='commit %h%n%an %ae %cn %ce%n%B' main > "$historico"

# Mostra só o commit: repetir aqui o que foi achado espalharia o segredo.
procurar() { # descrição, opções do grep, padrão
  local linhas commits
  linhas="$(grep -a -n -m 20 "$2" -e "$3" "$historico" | cut -d: -f1 || true)"
  [ -n "$linhas" ] || return 0
  commits="$(while read -r n; do
      head -n "$n" "$historico" | grep -a '^commit [0-9a-f]\{7,\}$' | tail -n 1 | cut -d' ' -f2
    done <<<"$linhas" | sort -u | tr '\n' ' ')"
  acusar "$1, em: $commits"
}
procurar "chave privada" -E '-----BEGIN [A-Z ]*PRIVATE KEY-----'
procurar "token do GitHub" -E '(gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})'
procurar "chave da AWS" -E '(AKIA|ASIA)[A-Z0-9]{16}'
procurar "chave de API" -E '(sk-[A-Za-z0-9_-]{24,}|AIza[A-Za-z0-9_-]{35}|xox[abprs]-[A-Za-z0-9-]{10,})'
procurar "senha em endereço" -E '[a-z]+://[^/[:space:]:@"]+:[^/[:space:]:@"$]{4,}@[A-Za-z0-9]'

# Nomes de clientes, sistemas e pessoas. O arquivo fica fora do Git: a lista já seria um vazamento.
if [ -f .termos-sensiveis ]; then
  n=0
  while IFS= read -r termo || [ -n "$termo" ]; do
    n=$((n + 1))
    [ -z "$termo" ] || [[ "$termo" == \#* ]] || procurar "termo da linha $n de .termos-sensiveis" -iF "$termo"
  done < .termos-sensiveis
else
  echo "Aviso: não há .termos-sensiveis. Só os padrões gerais foram conferidos." >&2
fi
[ "$achados" -eq 0 ] || falhar "nada foi enviado. Tire os dados acima também do histórico"

# --- Envio -----------------------------------------------------------------------------------------------------
# A configuração do curl vai pela entrada padrão, para o token não aparecer na lista de processos.
resposta="$(printf 'header = "Authorization: Bearer %s"\n' "$token" \
  | curl -sS --max-time 30 -K - -H 'Accept: application/vnd.github+json' -w '\n%{http_code}' \
      "https://api.github.com/repos/$repositorio")" || falhar "sem conexão com o GitHub"
case "${resposta##*$'\n'}" in
  200) ;;
  401) falhar "o GitHub recusou o token" ;;
  404) falhar "o repositório $repositorio não existe ou o token não o alcança. Crie-o vazio e privado no GitHub" ;;
  *) falhar "o GitHub respondeu ${resposta##*$'\n'}" ;;
esac
if ! grep -Eq '^  "private": true|"private":true' <<<"$resposta" && [ "$publico" = nao ]; then
  falhar "$repositorio é público. Se for mesmo o que quer, repita com --publico"
fi

git config --get remote.origin.url >/dev/null 2>&1 || git remote add origin "$url"
[ "$(git config --get remote.origin.url)" = "$url" ] || falhar "o remoto origin aponta para outro repositório: $(git config --get remote.origin.url)"

# O Git pede o usuário e a senha a este mesmo processo, sem gravar nada.
export LOGSPEC_TOKEN="$token" GIT_TERMINAL_PROMPT=0
remoto() {
  git -c credential.helper= \
    -c credential.helper='!f() { [ "$1" = get ] && printf "username=x-access-token\npassword=%s\n" "$LOGSPEC_TOKEN"; :; }; f' "$@"
}

remoto fetch --quiet origin
if git rev-parse --verify --quiet origin/main >/dev/null; then
  if git merge-base --is-ancestor origin/main main; then
    :
  elif git merge-base --is-ancestor main origin/main; then
    git merge --ff-only --quiet origin/main
    echo "Trazidas as mudanças do GitHub."
  else
    falhar "a main daqui e a do GitHub têm commits diferentes. Junte as duas à mão, com git merge origin/main"
  fi
fi
remoto push --set-upstream origin main:main
echo "Sincronizado com https://github.com/$repositorio"
