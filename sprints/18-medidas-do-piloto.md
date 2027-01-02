# Sprint 18: Medidas do piloto

**Objetivo:** Gravar cada sugestão de regra e o que a pessoa fez com ela, para ter números antes de existir qualquer agente.

Vem primeiro porque o ponto de partida precisa ser medido com o processo de hoje. Depois dos agentes, não dá mais.

## Leia antes

- docs/10-agentes.md (Medidas, Banco)
- docs/05-assistente-lm-studio.md (Função 2)
- docs/09-log-continuo.md (Processamento)
- docs/06-api-e-banco.md

## Tarefas

- [ ] 18.1 Migração `V6` com `sugestao`, `tentativa` e `medida_semanal`
- [ ] 18.2 Gravar a sugestão e cada tentativa: pedido, resposta, erros, início e fim. A tela continua igual, e a sugestão passa a sobreviver a um reinício
- [ ] 18.3 Ligar a versão salva à sugestão: a tela envia o id ao salvar, e o servidor grava a hora e se a regra ficou igual à sugerida
- [ ] 18.4 Gravar quando a sugestão foi aberta no editor e quando foi descartada
- [ ] 18.5 Contar por semana os eventos processados e os sem regra de cada log, na transação do processamento, sem recontar o que for reprocessado
- [ ] 18.6 API e tela Medidas, em Configurações: as cinco medidas de `docs/10-agentes.md`, por log e período, com a quantidade de casos ao lado de cada uma

## Critérios de aceite

- [ ] Uma sugestão aprovada na segunda tentativa deixa duas tentativas gravadas, com o erro da primeira
- [ ] Salvar sem mudar conta como igual; mudar só a posição do bloco também; trocar um formato, não
- [ ] Salvar uma regra que não veio de sugestão não muda nenhuma medida de acerto
- [ ] Reprocessar um período não muda os eventos sem regra da semana
- [ ] Reiniciar o servidor durante uma sugestão a deixa como `FALHOU`, com o motivo, e não presa em andamento
- [ ] Excluir um log ou uma análise apaga as sugestões e tentativas deles
- [ ] Sem nenhum caso, a tela diz que ainda não há dados, e não mostra 0%
- [ ] A migração roda em um banco com análises e logs, e eles continuam abrindo

## Fora deste sprint

- Medir o passado: a contagem começa quando a migração roda.
- Gráficos.

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
