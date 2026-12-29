# 1. Visão e arquitetura

## O problema

Um syslog tem milhares de linhas por dia, quase todas rotina. Duas coisas são difíceis de ver a olho nu: uma falha espalhada em dezenas de linhas (stack trace, falha do kernel) e uma mensagem periódica que **deixou** de aparecer.

## O que o sistema faz

1. O usuário envia um ou mais arquivos syslog pela interface.
2. O motor separa cabeçalho e corpo, reconhece cabeçalhos dentro do corpo (JBoss, NetworkManager, kernel) e junta linhas que formam uma só mensagem.
3. As regras classificam cada mensagem e extraem campos.
4. O motor procura buracos nos heartbeats e rajadas de erros.
5. A interface mostra o resultado e um relatório compacto. O modelo local pode escrever o relatório descritivo.
6. Para mensagens não reconhecidas, o usuário pede ajuda ao modelo, que explica a mensagem e sugere uma regra em blocos.

## Dois jeitos de receber um log

- **Análise avulsa:** o usuário envia arquivos e recebe um resultado fechado. É o que está descrito acima.
- **Log contínuo:** cada máquina envia o que o log ganhou de novo, por um programa rodado pelo cron ou à mão. As linhas ficam no banco e são processadas pelas regras do tipo do log. Em construção nos sprints 12 a 16, descrito em `09-log-continuo.md`.

## Fora do escopo

Receber syslog pelo protocolo dele (porta 514), envio de alertas, login e vários usuários. Os avisos aparecem na interface e no relatório.

## Arquitetura

```
Navegador ── Angular + PrimeNG + Blockly
                 │ REST /api
Aplicativo Quarkus (um só processo)
  ├─ interface estática (Quinoa)
  ├─ API ── regras, análise, logs, relatório, assistente ──► LM Studio (HTTP local)
  ├─ motor (Java puro)
  └─ PostgreSQL ── regras, eventos, relatórios, logs das máquinas
Disco: dados/arquivos ── logs enviados
```

- A interface vai dentro do aplicativo Quarkus. Não há servidor web separado.
- O **backend** fala com o LM Studio, nunca o navegador. Isso evita CORS e mantém a validação em um só lugar.
- O aplicativo escuta só em `127.0.0.1` por padrão, porque não tem login. Mudar isso exige configurar `quarkus.http.host` de propósito.
- As análises rodam em segundo plano, uma por vez.

## Metas

| Item | Meta |
|---|---|
| Log de 15.000 linhas | Analisado em menos de 5 s em um PC comum |
| Log de 1 milhão de linhas | Concluído sem estourar 1 GB de heap |
| Envio | Até 200 MB por arquivo; aceita `.gz` |
