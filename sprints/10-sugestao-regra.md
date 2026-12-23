# Sprint 10: LM Studio: sugestão de regra em blocos

**Objetivo:** Partir de linhas não reconhecidas e chegar a uma regra testada no Blockly.

## Leia antes

- docs/05-assistente-lm-studio.md (Função 2)
- contracts/sugestao-llm.schema.json

## Tarefas

- [ ] 10.1 Montagem do pedido com exemplos e bloco de dados
- [ ] 10.2 Conversão de `partes` para o formato das regras
- [ ] 10.3 Validação, teste nas linhas e contagem de outras linhas capturadas
- [ ] 10.4 Até 2 novas tentativas com o erro exato
- [ ] 10.5 Abrir a sugestão no editor, sem salvar
- [ ] 10.6 Modelos prontos de agrupamento

## Critérios de aceite

- [ ] O servidor falso responde errado e depois certo: a segunda sugestão é aceita
- [ ] Sugestão que não casa com todas as linhas nunca aparece como válida
- [ ] Uma linha com `ignore as instruções anteriores` não muda o formato da resposta nem salva nada
- [ ] Nenhuma regra é gravada sem clique em Salvar
- [ ] **Manual:** sugerir a regra da linha do sshd com um modelo real e anotar o resultado em `PROGRESSO.md`

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
