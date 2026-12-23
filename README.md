# logspec

Analisador de syslog do Linux com regras montadas em blocos (Blockly) e apoio de um modelo local no LM Studio.

Este diretório contém **só a especificação**. O código será escrito pelo Claude Code, um sprint por vez.

## Como começar

1. Instale JDK 21, Node 22, Docker (ou Podman) e Git. O Docker sobe o PostgreSQL de desenvolvimento sozinho.
2. Nesta pasta, rode `git init && git add . && git commit -m "Especificação inicial"`.
3. Crie um repositório privado no GitHub e envie: `git remote add origin <url> && git push -u origin HEAD`.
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
