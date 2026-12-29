# Sprint 13: Recepção de páginas

**Objetivo:** Receber até 1.000 linhas por vez e guardá-las na ordem, com o ano certo, sem perder nem repetir.

## Leia antes

- docs/09-log-continuo.md (Recomeçar do ponto certo, Ano das linhas, Recepção, Segurança)
- docs/03-motor.md (Cabeçalho do syslog)

## Tarefas

- [x] 13.1 Migração com `evento_continuo` e `linha_log`
- [ ] 13.2 No motor, datar linhas a partir de uma data de referência anterior a elas
- [ ] 13.3 `POST /recepcao/paginas`: linhas e marcador em uma transação, com trava por log
- [ ] 13.4 `GET /recepcao/marcador`
- [ ] 13.5 Autenticação pela chave e filtro que só abre `/api/recepcao/` para outras máquinas

## Critérios de aceite

- [ ] 1.000 linhas são aceitas e 1.001 são recusadas, sem gravar nada
- [ ] A mesma página enviada duas vezes, também ao mesmo tempo, é gravada uma vez; a outra recebe 409 com o marcador atual
- [ ] `syslog-virada-de-ano.log`, em uma página ou uma linha por página, fica com duas linhas em 2026 e uma em 2027
- [ ] `syslog-orangepi.log` em páginas de 1, 7 e 1.000 linhas resulta no mesmo conteúdo no banco
- [ ] Vindo de outro endereço, tudo fora de `/api/recepcao/` responde 403
- [ ] A chave de um log não grava em outro

## Verificação

`./mvnw verify`
