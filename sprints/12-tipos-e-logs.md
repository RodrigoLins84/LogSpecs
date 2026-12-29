# Sprint 12: Cadastro de tipos de log e logs

**Objetivo:** Dizer quais máquinas têm log e que regras valem para cada tipo.

## Leia antes

- docs/09-log-continuo.md (Conceitos, Banco, Telas, Segurança)
- docs/06-api-e-banco.md

## Tarefas

- [x] 12.1 Atualizar o escopo em `docs/01-visao-e-arquitetura.md`, que hoje exclui a leitura contínua
- [x] 12.2 Migração com `tipo_log` e `log_maquina`
- [x] 12.3 API de tipos: listar, criar, alterar e excluir
- [x] 12.4 API de logs: listar, criar, alterar, excluir e trocar a chave
- [x] 12.5 Telas Tipos de log e Cadastro de log, com a chave mostrada uma vez
- [x] 12.6 Criar um conjunto de regras pela interface, vazio ou copiado de outro. Hoje só a API cria (D49), e cada tipo precisa do seu

## Critérios de aceite

- [ ] Excluir um tipo em uso responde 409 e diz quais logs o usam
- [ ] A chave não aparece no banco, no log do aplicativo nem em nenhuma consulta depois da criação
- [ ] Dois logs com a mesma máquina e o mesmo nome são recusados com o campo no erro
- [ ] Pela interface, dá para criar um conjunto, um tipo que o usa e um log desse tipo
- [ ] A migração roda em um banco com análises, e elas continuam abrindo

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
