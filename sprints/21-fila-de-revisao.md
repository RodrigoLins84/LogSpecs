# Sprint 21: Fila de revisão

**Objetivo:** Conferir as propostas em sequência, aceitar, corrigir ou descartar, e aplicar ao log.

## Leia antes

- docs/10-agentes.md (O ciclo, Situações, Proteções)
- docs/07-interface.md (Regras, Linhas sem regra)
- docs/04-blockly.md

## Tarefas

- [ ] 21.1 API: propostas por log e situação, com mensagens, tentativas, erros e conflitos; abrir, descartar e devolver à fila
- [ ] 21.2 Testar a proposta de novo ao abrir, com a versão mais nova, e dizer o que mudou
- [ ] 21.3 Tela Revisão: lista com nome da regra, processo, ocorrências, situação e avisos, das mais frequentes para as menos. A tela Log mostra quantas esperam
- [ ] 21.4 Abrir a proposta no editor de blocos, com as linhas no teste ao vivo e os conflitos ao lado. Ao salvar, oferecer a próxima
- [ ] 21.5 Histórico do grupo: o que cada agente recebeu, respondeu e decidiu
- [ ] 21.6 No fim, oferecer reprocessar uma vez o período da rodada, com todas as regras aceitas

## Critérios de aceite

- [ ] Nenhuma regra é gravada sem o clique em Salvar, e cada uma vira uma versão
- [ ] Aceitar três propostas seguidas funciona sem conflito de versão, e a terceira é testada com as duas primeiras já salvas
- [ ] Uma proposta que deixou de servir, porque outra regra salva já reconhece as mensagens, abre com esse aviso
- [ ] Uma proposta `COM_ERROS` ou `SEM_PROPOSTA` abre no editor para a pessoa terminar
- [ ] Descartar tira da lista, e a próxima rodada não repete o grupo. Dá para desfazer
- [ ] Depois de reprocessar, as mensagens aceitas somem de Linhas sem regra
- [ ] As medidas do sprint 18 contam as propostas, separadas das sugestões pedidas uma a uma
- [ ] Texto do log e do modelo aparece como texto no histórico, sem interpretar HTML
- [ ] `npm run e2e` faz o caminho inteiro: preparar, revisar, salvar e reprocessar

## Fora deste sprint

- Aceitar várias propostas com um clique.

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
