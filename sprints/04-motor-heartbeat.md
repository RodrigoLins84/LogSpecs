# Sprint 4: Motor: heartbeats, rajadas e relatório compacto

**Objetivo:** Completar o motor. Aqui termina a primeira etapa do projeto.

## Leia antes

- docs/02-regras-json.md (Heartbeats e Rajadas)
- docs/03-motor.md (etapas 7, 8 e Relatório)

## Tarefas

- [x] 4.1 Os 4 tipos de falha de heartbeat, `logSemLinhas` e ocorrências perdidas
- [x] 4.2 Sugestão de intervalo pela mediana
- [x] 4.3 Rajadas
- [x] 4.4 `ResultadoAnalise` em JSON e em texto com teto de 500 tokens
- [x] 4.5 Modo de linha de comando com `@QuarkusMain`: `java -jar quarkus-run.jar analisar --regras R --data D arquivo...`, sem precisar de banco
- [x] 4.6 Teste de desempenho com log gerado

## Critérios de aceite

- [x] **Saída idêntica a `examples/syslog-orangepi.esperado.json`**
- [x] Um teste para cada tipo de falha, incluindo relógio que volta e log parado (`logSemLinhas`)
- [x] A sugestão para `gpio_leitura` fica entre 11 e 12 s
- [x] 15.000 linhas em menos de 5 s
- [x] 1 milhão de linhas com `-Xmx1g`
- [x] A linha de comando funciona com o PostgreSQL desligado

## Verificação

`./mvnw verify`
