# Sprint 2: Motor: validação e aplicação das regras

**Objetivo:** Classificar cada registro e recusar regras inválidas com mensagens claras.

## Leia antes

- docs/02-regras-json.md
- docs/03-motor.md (etapa 6)

## Tarefas

- [x] 2.1 Validação por `contracts/regras.schema.json`
- [x] 2.2 Validações extras da tabela de códigos, com `caminho`, `codigo` e `mensagem`
- [x] 2.3 Aplicação por prioridade e ordem, com `quando`
- [ ] 2.4 Severidade fixa e `DO_NIVEL`
- [ ] 2.5 Evento `NAO_RECONHECIDO` para o resto

## Critérios de aceite

- [ ] `examples/orangepi.regras.json` valida sem erros
- [ ] Um teste para cada código de validação
- [ ] `Regras do fail Over atualizadas` fica com severidade `INFO`
- [ ] A linha `<warn>` do NetworkManager fica `NAO_RECONHECIDO` com severidade `AVISO`
- [ ] Contagens `porRegra` iguais ao esperado, exceto as regras que dependem de agrupamento

## Verificação

`./mvnw verify`
