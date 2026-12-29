# Sprint 14: Enviador remoto

**Objetivo:** Um jar no cron da máquina remota que manda o que há de novo e recomeça de onde parou.

## Leia antes

- docs/09-log-continuo.md (Recomeçar do ponto certo, Ano das linhas, Enviador)

## Tarefas

- [ ] 14.1 Projeto `enviador/`, com `pom.xml` próprio, `release 11` e jar único; incluir no CI, com teste do jar em Java 12
- [ ] 14.2 Leitura em páginas a partir de uma posição, sem carregar o arquivo na memória
- [ ] 14.3 Configuração, trava entre execuções e estado gravado de forma atômica
- [ ] 14.4 Envio página a página até o fim, com novas tentativas e tratamento do 409
- [ ] 14.5 Rotação: terminar o arquivo antigo, também em `.gz`, antes do atual
- [ ] 14.6 Primeiro envio: todos os arquivos rotacionados, do mais antigo para o atual, e a data de referência
- [ ] 14.7 Instalação no `README.md`: permissões, cron, porta só na VPN e teste

## Critérios de aceite

Os automáticos rodam o jar contra o servidor real, com banco de teste.

- [ ] Interrompido à força em qualquer página, a execução seguinte completa o log sem perda nem repetição
- [ ] O mesmo quando o servidor grava a página, mas a resposta se perde
- [ ] O mesmo com o arquivo de estado apagado
- [ ] Rotação entre duas execuções: nenhuma linha perdida, com `syslog.1` e com `.gz`
- [ ] Primeiro envio com `syslog.3.gz`, `syslog.2.gz`, `syslog.1` e `syslog`: tudo no banco, em ordem, também se for interrompido no meio
- [ ] Um histórico com duas viradas de ano, dividido entre os arquivos, recebe os anos certos
- [ ] Um `.gz` corrompido não impede o envio dos seguintes e gera um aviso
- [ ] Uma linha pela metade só é enviada depois de completa
- [ ] Duas execuções ao mesmo tempo: a segunda sai sem enviar
- [ ] Um arquivo de 200 MB é enviado com `-Xmx64m`
- [ ] **Manual:** na máquina real, com Java 12 e pela VPN: primeiro envio completo e um dia no cron, com a contagem de linhas conferida; anotar em `PROGRESSO.md`

## Verificação

`./mvnw verify` na raiz e `../mvnw verify` em `enviador/`
