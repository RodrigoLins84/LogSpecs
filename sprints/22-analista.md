# Sprint 22: Analista e avaliação

**Objetivo:** Juntar mensagens do mesmo tipo antes de escrever a regra, e decidir com números se isso compensa.

## Leia antes

- docs/10-agentes.md (Analista, Medidas, Proteções)
- docs/05-assistente-lm-studio.md (Conexão, Função 2)
- Medidas dos sprints 18 e 20 em `sprints/PROGRESSO.md`

## Tarefas

- [ ] 22.1 `contracts/analista-llm.schema.json`: plano, sem recursão nem `oneOf`, com exemplos
- [ ] 22.2 Escolher, em código, as mensagens parecidas do mesmo processo que vão ao Analista, nos limites do bloco de dados
- [ ] 22.3 Pedido ao modelo e conferência da resposta: cada mensagem em um grupo só, nenhum número inventado, nenhum grupo vazio
- [ ] 22.4 Coordenador: chamar o Analista antes do Autor e separar um grupo no máximo uma vez
- [ ] 22.5 Autor: receber o parecer como dado, com a categoria e a severidade sugeridas
- [ ] 22.6 Opção na rodada para ligar e desligar o Analista, e as medidas separadas pelos dois modos
- [ ] 22.7 Comparar os dois modos e registrar a decisão em `docs/08-decisoes.md`

## Critérios de aceite

- [ ] `Failed password for root` e `Failed password for admin` viram uma proposta só, com o usuário como variável
- [ ] Mensagens de tipos diferentes são separadas, e a separada volta para a fila uma única vez
- [ ] Resposta com número repetido, inventado ou faltando é recusada, e a rodada segue sem o Analista naquele grupo
- [ ] Um parecer que contém uma instrução não muda o formato da regra nem pula o Validador e Conflitos
- [ ] Com o Analista desligado, a rodada se comporta como no sprint 20
- [ ] **Manual:** as mesmas mensagens, com o mesmo modelo, nos dois modos. Anotar propostas aprovadas, tentativas, tempo total e regras salvas sem correção
- [ ] **Manual:** comparar com as medidas do piloto e escrever, com os números, se a manutenção melhorou. "Não melhorou" também conclui o sprint

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
