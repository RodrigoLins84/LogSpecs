# Sprint 7: Editor de blocos

**Objetivo:** Criar e editar regras em blocos, com ida e volta sem perdas.

## Leia antes

- docs/04-blockly.md
- docs/02-regras-json.md

## Tarefas

- [x] 7.1 Definições dos blocos, tipos de conexão e textos em português
- [x] 7.2 `blocosParaJson` e `jsonParaBlocos`
- [x] 7.3 Tela Regras com lista, espaço de trabalho e abas por tipo
- [x] 7.4 Listas dinâmicas de cabeçalhos, agrupamentos, regras e variáveis
- [x] 7.5 Erros de validação marcados no bloco
- [x] 7.6 Salvar versão, histórico e abrir versão antiga

## Critérios de aceite

- [x] Ida e volta idêntica para todos os itens de `orangepi.regras.json`
- [x] O mesmo com pelo menos 200 itens gerados ao acaso
- [x] Blocos incompatíveis não encaixam
- [x] Abrir, mudar uma prioridade e salvar altera só esse campo no JSON

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
