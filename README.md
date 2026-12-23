# logspec

Analisador de syslog do Linux com regras montadas em blocos (Blockly) e apoio de um modelo local no LM Studio.

O código é escrito pelo Claude Code, um sprint por vez. O andamento está em `sprints/PROGRESSO.md`.

## Como rodar

Precisa de JDK 21 e dos programas do servidor PostgreSQL 16 ou mais novo (`initdb`, `pg_ctl`, `psql`). Não usa contêineres.

```bash
./banco-local.sh iniciar     # banco do projeto em 127.0.0.1:5433, dados em dados/postgres
./mvnw quarkus:dev           # http://localhost:8080

./mvnw package               # gera o aplicativo com a interface dentro
java -jar target/quarkus-app/quarkus-run.jar
```

Para analisar pela linha de comando, sem banco:

```
java -jar target/quarkus-app/quarkus-run.jar analisar --regras REGRAS.json --data AAAA-MM-DD ARQUIVO...
```

Para usar outro banco, defina `LOGSPEC_DB_URL`, `LOGSPEC_DB_USUARIO` e `LOGSPEC_DB_SENHA`.

## Como começar

1. Instale JDK 21, Node 22, PostgreSQL e Git.
2. Nesta pasta, rode `git init && git add . && git commit -m "Especificação inicial"`.
3. Opcional: para usar o CI, crie um repositório privado no GitHub e envie: `git remote add origin <url> && git push -u origin HEAD`.
4. Abra o Claude Code com `claude` e digite `/sprint 0`.
5. Ao fim de cada sprint, confira os critérios de aceite, faça o commit e o push, limpe a conversa com `/clear` e chame o próximo.

## O que há aqui

| Caminho | Conteúdo |
|---|---|
| `CLAUDE.md` | Regras do projeto, lidas pelo Claude Code em toda sessão |
| `docs/` | Especificação do sistema |
| `sprints/` | Tarefas e critérios de aceite de cada sprint |
| `contracts/` | Formatos que o código precisa respeitar (JSON Schema e SQL) |
| `examples/` | Regras e logs de exemplo, com o resultado esperado |
