# Sprint 7: Editor de blocos

**Objetivo:** Criar e editar regras em blocos, com ida e volta sem perdas.

## Leia antes

- docs/04-blockly.md
- docs/02-regras-json.md

## Tarefas

- [ ] 7.1 Definições dos blocos, tipos de conexão e textos em português
- [ ] 7.2 `blocosParaJson` e `jsonParaBlocos`
- [ ] 7.3 Tela Regras com lista, espaço de trabalho e abas por tipo
- [ ] 7.4 Listas dinâmicas de cabeçalhos, agrupamentos, regras e variáveis
- [ ] 7.5 Erros de validação marcados no bloco
- [ ] 7.6 Salvar versão, histórico e abrir versão antiga

## Critérios de aceite

- [ ] Ida e volta idêntica para todos os itens de `orangepi.regras.json`
- [ ] O mesmo com pelo menos 200 itens gerados ao acaso
- [ ] Blocos incompatíveis não encaixam
- [ ] Abrir, mudar uma prioridade e salvar altera só esse campo no JSON

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
