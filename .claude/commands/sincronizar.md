---
description: Sincroniza a main com o GitHub. Uso - /sincronizar TOKEN [USUARIO/REPOSITORIO]
argument-hint: <token> [usuario/repositorio, só na primeira vez]
allowed-tools: Bash(./sincronizar-github.sh:*), Bash(git status:*), Bash(git log:*)
disable-model-invocation: true
---

Sincronize este projeto com o GitHub. Argumentos: $ARGUMENTS

O primeiro argumento é o token; o segundo, se houver, é o repositório.

1. Sem token, peça para repetir com `/sincronizar TOKEN` e pare.
2. Rode `git status --short`. Se houver mudanças sem commit, mostre quais são, pergunte se deve fazer o commit e espere a resposta.
3. Rode, na raiz do projeto, passando o token pela entrada padrão para ele não aparecer na lista de processos. Sem repositório, deixe só o `""`:

   ```bash
   ./sincronizar-github.sh "" USUARIO/REPOSITORIO <<'FIM'
   TOKEN
   FIM
   ```

4. Diga o resultado em poucas linhas: o que foi enviado ou trazido, ou por que parou.

Cuidados:

- Nunca repita o token na resposta nem o grave em arquivo, memória, commit ou configuração do Git.
- Se o comando apontar dados sensíveis, pare e explique onde estão. Não mude `.termos-sensiveis` nem o verificador para passar.
- Não use `--publico`, não force o envio, não reescreva o histórico e não resolva divergências sem o usuário pedir.
