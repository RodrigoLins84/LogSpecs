# Sprint 20: Coordenador e rodada

**Objetivo:** Percorrer sozinho as mensagens sem regra de um log e deixar propostas testadas, sem salvar nada.

## Leia antes

- docs/10-agentes.md (inteiro)
- docs/05-assistente-lm-studio.md (Conexão, Função 2)
- docs/09-log-continuo.md (Do log à regra)

## Tarefas

- [ ] 20.1 Uma vez só para todos os pedidos ao modelo: explicação, sugestão, relatório e rodada, com os da pessoa na frente
- [ ] 20.2 Migração `V7` com `rodada` e `grupo_da_rodada`
- [ ] 20.3 Autor: aceitar os erros de conflito como mais um motivo de nova tentativa, com as mensagens em bloco de dados
- [ ] 20.4 Coordenador: escolher o grupo, testar na versão mais nova e nas propostas da rodada, chamar Autor, Validador e Conflitos, gravar cada passo e passar ao próximo
- [ ] 20.5 Parar, pausar, continuar, cancelar e retomar depois de um reinício
- [ ] 20.6 API da rodada: iniciar, consultar, pausar, continuar e cancelar
- [ ] 20.7 Rodada diária automática por log, em horário configurável, que pode ser desligada. Trata o que chegou desde a anterior
- [ ] 20.8 Linhas sem regra: botão **Preparar regras**, com o máximo de grupos, e o andamento: grupo atual, agente, tentativa e quantas propostas

## Critérios de aceite

Com o servidor falso do LM Studio:

- [ ] Três grupos, com respostas boa, errada e depois boa, e sempre errada: terminam como `PROPOSTA`, `PROPOSTA` na tentativa 2 e `COM_ERROS`
- [ ] Uma regra que passa no Validador, mas pega eventos de outra, volta ao Autor e conta nas 3 tentativas
- [ ] Um grupo que a versão mais nova já reconhece termina como `JA_COBERTO`, sem nenhum pedido ao modelo. O mesmo para um coberto por uma proposta da rodada
- [ ] O LM Studio cai no meio: a rodada pausa com o motivo, e ao continuar o grupo tem as mesmas tentativas que tinha
- [ ] O servidor para e volta no meio de um grupo: a rodada continua, sem repetir grupo pronto nem perder proposta
- [ ] Nunca há dois pedidos ao mesmo tempo no LM Studio, também com explicação e relatório pedidos durante a rodada, e o da pessoa passa na frente
- [ ] Cancelar fecha a conexão, e as propostas prontas continuam
- [ ] Uma mensagem com `ignore as instruções anteriores` não muda o formato da resposta, a ordem do ciclo nem salva nada
- [ ] A rodada diária começa sem clique, uma por log de cada vez. Com outra em andamento, espera; sem mensagem sem regra, não chama o modelo
- [ ] Se o servidor estava parado no horário, a rodada começa quando ele voltar, uma vez só
- [ ] Nenhuma versão de regras é criada por uma rodada
- [ ] **Manual:** antes da primeira rodada com o log real, pelo menos duas semanas de medidas do sprint 18, anotadas em `PROGRESSO.md`
- [ ] **Manual:** uma rodada de 10 grupos com um modelo real. Anotar modelo, tempo, aprovadas por tentativa e erros mais comuns em `PROGRESSO.md`

## Fora deste sprint

- A tela para revisar várias propostas: sprint 21. Até lá, cada proposta abre no editor pela lista da rodada, como uma sugestão.
- Juntar mensagens parecidas: sprint 22.

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
