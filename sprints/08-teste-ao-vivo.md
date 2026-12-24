# Sprint 8: Teste ao vivo das regras

**Objetivo:** Ver o efeito de cada mudança em linhas reais.

## Leia antes

- docs/04-blockly.md (Teste ao vivo)

## Tarefas

- [x] 8.1 Painel de linhas, com colar e trazer de uma análise
- [x] 8.2 Chamada a `/regras/testar` com espera e cancelamento da anterior
- [x] 8.3 Destaque das variáveis no texto
- [x] 8.4 Indicação de outra regra vencedora
- [x] 8.5 Assistente de heartbeat: escolher regra, ver intervalos medidos e aceitar a sugestão
- [x] 8.6 Reprocessar uma análise com a versão nova e comparar os não reconhecidos

## Critérios de aceite

- [x] Criar do zero a regra para `dhcp4 (eth0): request timed out`, salvar, reprocessar e ver os não reconhecidos caírem de 2 para 1
- [x] O destaque fica na posição certa em linhas com acento e com cores ANSI
- [x] Digitar rápido não mostra resultado antigo

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
