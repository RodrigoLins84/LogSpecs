# Sprint 14: Enviador remoto

**Objetivo:** Um jar no cron da máquina remota que manda o que há de novo e recomeça de onde parou.

## Leia antes

- docs/09-log-continuo.md (Recomeçar do ponto certo, Ano das linhas, Enviador)

## Tarefas

- [x] 14.1 Projeto `enviador/`, com `pom.xml` próprio, `release 11` e jar único; incluir no CI, com teste do jar em Java 12
- [x] 14.2 Leitura em páginas a partir de uma posição, sem carregar o arquivo na memória
- [x] 14.3 Configuração, trava entre execuções e estado gravado de forma atômica
- [x] 14.4 Envio página a página até o fim, com novas tentativas e tratamento do 409
- [x] 14.5 Rotação: terminar o arquivo antigo, também em `.gz`, antes do atual
- [x] 14.6 Primeiro envio: todos os arquivos rotacionados, do mais antigo para o atual, e a data de referência
- [x] 14.7 Instalação no `README.md`: permissões, cron, porta só na VPN e teste

## Critérios de aceite

Os automáticos rodam o jar contra o servidor real, com banco de teste.

- [x] Interrompido à força em qualquer página, a execução seguinte completa o log sem perda nem repetição
- [x] O mesmo quando o servidor grava a página, mas a resposta se perde
- [x] O mesmo com o arquivo de estado apagado
- [x] Rotação entre duas execuções: nenhuma linha perdida, com `syslog.1` e com `.gz`
- [x] Primeiro envio com `syslog.3.gz`, `syslog.2.gz`, `syslog.1` e `syslog`: tudo no banco, em ordem, também se for interrompido no meio
- [x] Um histórico com duas viradas de ano, dividido entre os arquivos, recebe os anos certos
- [x] Um `.gz` corrompido não impede o envio dos seguintes e gera um aviso
- [x] Uma linha pela metade só é enviada depois de completa
- [x] Duas execuções ao mesmo tempo: a segunda sai sem enviar
- [x] Um arquivo de 200 MB é enviado com `-Xmx64m`
- [ ] **Manual:** na máquina real, com Java 12 e pela VPN: primeiro envio completo e um dia no cron, com a contagem de linhas conferida; anotar em `PROGRESSO.md` (primeiro envio conferido em 29/12/2026; o dia no cron não foi verificado, e o usuário encerrou o sprint assim)

## Verificação

`./mvnw verify` na raiz e `../mvnw verify` em `enviador/`
