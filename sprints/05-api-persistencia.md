# Sprint 5: API e persistência

**Objetivo:** Enviar arquivos, analisar em segundo plano e consultar o resultado.

## Leia antes

- docs/06-api-e-banco.md
- contracts/banco.sql

## Tarefas

- [ ] 5.1 Conjuntos e versões de regras, com 409 em edição concorrente
- [ ] 5.2 Envio de arquivos e fila com uma análise por vez
- [ ] 5.3 Análises interrompidas por reinício voltam como `FALHOU`, com o motivo
- [ ] 5.4 Gravação de eventos em lote
- [ ] 5.5 Consultas com filtros e página
- [ ] 5.6 Reprocessar e excluir
- [ ] 5.7 `/regras/validar`, `/regras/testar` e `/regras/sugerir-heartbeat`
- [ ] 5.8 Carga do conjunto de exemplo no primeiro uso

## Critérios de aceite

- [ ] Teste de ponta a ponta: enviar o log de exemplo e receber o relatório esperado
- [ ] Nome de arquivo `../../x` não escreve fora de `dados/arquivos`
- [ ] `.gz` que descompacta além do limite é recusado sem encher o disco
- [ ] Filtros testados em conjunto
- [ ] O OpenAPI descreve todos os endpoints

## Verificação

`./mvnw verify`
