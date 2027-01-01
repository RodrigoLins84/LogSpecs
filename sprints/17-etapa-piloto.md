# Sprint 17: Etapa piloto

**Objetivo:** Trabalhar a partir da tela Log: ver os logs, filtrar, criar regras para o que nenhuma reconheceu e analisar um período.

Feito a pedidos diretos do usuário, sem planejamento anterior. Este arquivo foi escrito no fim, a partir do que foi entregue.

## Leia antes

- docs/09-log-continuo.md (Telas)
- docs/07-interface.md
- docs/05-assistente-lm-studio.md

## Tarefas

- [x] 17.1 Tela Linhas sem regra: agrupa as mensagens de um período do log, com Explicar e Sugerir regra
- [x] 17.2 Filtro de severidade na tela Log, ao lado do de situação
- [x] 17.3 Resumo do período por severidade, abaixo da legenda
- [x] 17.4 Botão Criar análise do período
- [x] 17.5 Barra lateral com os logs disponíveis
- [x] 17.6 Tela Log como página inicial, e menu agrupado em Configurações, com Sumário dos logs, Tipos de log, Cadastro de logs, Nova análise e Configurações do LLM

## Critérios de aceite

- [x] Uma regra sugerida a partir do log passa pela validação e pelo teste nas linhas, e só é salva quando o usuário confirma
- [x] Com 5 milhões de linhas em um log, filtrar um dia por severidade e contar as linhas dele por severidade levam, juntos, menos de 1 s
- [x] A soma do resumo por severidade é o total do período, com as linhas sem evento à parte
- [x] A análise do período tem todas as linhas dele, sem os filtros, e não muda se o log for excluído
- [x] Trocar de log pela barra lateral não deixa na tela nada do anterior
- [x] A página inicial abre um log que já recebeu linhas; sem nenhum log, diz onde cadastrar
- [ ] Manual: sugerir uma regra a partir do log com um modelo real no LM Studio

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
