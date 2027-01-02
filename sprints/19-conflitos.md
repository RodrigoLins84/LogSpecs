# Sprint 19: Agente de Conflitos

**Objetivo:** Mostrar quais regras disputam os mesmos eventos, qual vence e o que isso causa.

Não usa o modelo e já serve para as regras atuais, com ou sem os outros agentes.

## Leia antes

- docs/10-agentes.md (Conflitos)
- docs/02-regras-json.md (ordem das regras, `REGRA_ENCOBERTA`)
- docs/03-motor.md
- docs/07-interface.md (Regras)

## Tarefas

- [ ] 19.1 Motor: todas as regras que casam com um evento, na ordem em que são testadas. A primeira tem de ser a mesma de `AplicadorRegras.aplicar`
- [ ] 19.2 Motor: comparar as regras e classificar os cinco conflitos, com contagem, vencedora e até 5 exemplos
- [ ] 19.3 API em segundo plano, um por vez: o conjunto nos eventos de uma análise ou de um período do log, com andamento e cancelamento. Aceita regras ainda não salvas
- [ ] 19.4 Tela Regras: botão **Procurar conflitos**, com a escolha da análise ou do log e período. Problemas primeiro, e cada conflito abre a regra no editor
- [ ] 19.5 Sugestão de regra: conflitos da regra nova com as outras entram nos avisos, no lugar da contagem de eventos já reconhecidos

## Critérios de aceite

- [ ] Cada um dos cinco tipos tem um teste do motor em que aparece e um parecido em que não aparece
- [ ] Uma regra específica antes de uma geral aparece como disputa, e não como problema
- [ ] Prioridade alta vence uma regra que vem antes na lista, e regra inativa não entra em conflito
- [ ] `DO_NIVEL` usa a severidade de cada evento: só há classificação diferente se o resultado for diferente
- [ ] Uma regra nova que tira eventos da regra vigiada por um heartbeat é apontada como problema, com o nome do heartbeat
- [ ] Em `examples/orangepi.regras.json` com o log de exemplo, o resultado é conferido à mão e vira teste. `syslog-orangepi.esperado.json` não muda
- [ ] Com 500 mil eventos e 50 regras, termina em menos de 60 s com `-Xmx1g`. Se não der, anotar a medida e o motivo, sem mudar a meta em silêncio
- [ ] O resultado diz quantos eventos foram examinados e que só vale para eles
- [ ] Mensagem com HTML aparece como texto nos exemplos

## Fora deste sprint

- Provar que duas regras nunca entram em conflito, comparando só os padrões.
- Mudar a ordem ou apagar regras com um clique.

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
