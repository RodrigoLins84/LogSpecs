# Sprint 3: Motor: agrupamento de linhas

**Objetivo:** Juntar stack traces e falhas do kernel em um só evento.

## Leia antes

- docs/02-regras-json.md (Agrupamentos)
- docs/03-motor.md (etapa 5)

## Tarefas

- [x] 3.1 Modo `continuacao`
- [x] 3.2 Modo `inicio_fim`, com `fechamento`
- [x] 3.3 Separação por host, processo e PID
- [x] 3.4 Limites de linhas e de intervalo
- [x] 3.5 Campos capturados nas continuações
- [x] 3.6 Liberação dos eventos em ordem, sem guardar o log inteiro

## Critérios de aceite

- [ ] `grupos` igual ao esperado: stack trace com 7 linhas, sem a linha do CRON, e `causa` = `java.net.ConnectException`
- [ ] Dois stack traces intercalados, de PIDs diferentes, não se misturam
- [ ] Grupo do kernel sem linha de fim fecha com `fim_do_log`
- [ ] Um trace maior que `maxLinhas` não perde linhas: o excedente vira novo evento

## Verificação

`./mvnw verify`
