# Sprint 6: Interface: análises e resultados

**Objetivo:** Usar o sistema pelo navegador, ainda sem editor de regras.

## Leia antes

- docs/07-interface.md
- docs/06-api-e-banco.md

## Tarefas

- [x] 6.1 Cliente TypeScript gerado do OpenAPI
- [x] 6.2 Telas Análises e Nova análise
- [x] 6.3 Resultado: Resumo, Eventos com detalhe do grupo, Não reconhecidos agrupados
- [x] 6.4 Linha do tempo de heartbeats em SVG e tabela equivalente
- [x] 6.5 Estados de carregando, vazio e erro em todas as telas
- [x] 6.6 Teste Playwright do fluxo principal

## Critérios de aceite

- [x] Enviar o log de exemplo pelo navegador e ver os 2 heartbeats interrompidos, o stack trace e a rajada
- [x] Uma linha de log com `<script>` aparece como texto
- [x] Tabela de 100 mil eventos navega sem travar
- [x] Fluxo principal funciona só com teclado

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
