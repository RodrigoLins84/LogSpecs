# Sprint 15: Processamento contínuo

**Objetivo:** Aplicar as regras do tipo às linhas que chegam e dizer a situação de cada uma.

## Leia antes

- docs/09-log-continuo.md (Situação da linha, Processamento)
- docs/03-motor.md (Agrupamento, Regras)

## Tarefas

- [x] 15.1 Entrada do motor que recebe linhas já datadas e devolve só os eventos fechados
- [x] 15.2 Processador em segundo plano: eventos e situação das linhas na mesma transação
- [x] 15.3 Fechamento dos grupos depois de 10 minutos sem páginas
- [x] 15.4 Retomada ao iniciar o aplicativo
- [x] 15.5 Reprocessar período, pela API

## Critérios de aceite

- [x] `syslog-orangepi.log`, em páginas de 1, 7, 100 e 1.000 linhas, dá os mesmos eventos que `Analisador.analisar` com o arquivo inteiro
- [x] O mesmo com cortes sorteados e o processamento rodando entre as páginas
- [x] Um stack trace dividido entre duas páginas vira um evento só
- [x] Nenhuma linha fica sem situação, e toda linha processada aponta para o evento dela
- [x] Aplicativo parado no meio: ao voltar, completa sem eventos repetidos
- [x] Uma regra nova só muda linhas antigas depois de reprocessar o período
- [x] O motor continua sem importar Quarkus, Jakarta ou banco, e `syslog-orangepi.esperado.json` não muda

## Verificação

`./mvnw verify`
