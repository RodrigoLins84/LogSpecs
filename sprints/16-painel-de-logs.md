# Sprint 16: Painel de logs

**Objetivo:** Ver quais logs existem e ler qualquer período, sabendo o que foi processado.

## Leia antes

- docs/09-log-continuo.md (Situação da linha, Telas)
- docs/07-interface.md

## Tarefas

- [x] 16.1 API: resumo dos logs, linhas por período e contagem por situação
- [x] 16.2 Tela Logs, com os logs disponíveis
- [x] 16.3 Tela Log: data inicial e final, filtros de situação e texto, linhas sob demanda
- [x] 16.4 Legenda com cor, ícone, texto e contagem no período
- [x] 16.5 Detalhe do evento e botão Reprocessar período, com confirmação
- [ ] 16.6 Medir o espaço em disco por milhão de linhas e propor um prazo de guarda
- [ ] 16.7 Script de cópia de segurança do banco e dos arquivos, e de restauração (era a 11.4)

## Critérios de aceite

- [ ] As três situações aparecem na tela com a cor da legenda, e a soma das contagens é o total do período
- [ ] O filtro inclui as linhas nos horários exatos do início e do fim
- [ ] O período fica no endereço e sobrevive a recarregar a página
- [ ] Com 5 milhões de linhas em um log, abrir um dia leva menos de 1 s
- [ ] Restaurar a cópia de segurança em um banco vazio recupera regras, análises e logs, e o enviador continua sem perda nem repetição
- [ ] Uma linha com HTML aparece como texto
- [ ] A legenda é legível nos temas claro e escuro, e sem distinguir cores

## Verificação

`./mvnw verify`, depois `npm run lint`, `npm test` e `npm run e2e` em `src/main/webui`
