# Andamento

| Sprint | Tema | Situação | Data | Observações |
|---|---|---|---|---|
| 0 | Fundação | concluído | 23/12/2026 | Pendente: ver o CI passar no GitHub (repositório só local; os mesmos comandos passaram em um clone limpo). Sem contêineres, Quinoa 2.9.3 e Vitest 4.0.18: decisões D12 a D14 |
| 1 | Motor: leitura e cabeçalhos | concluído | 23/12/2026 | Sem pendências. A leitura do JSON só confere a forma; campos obrigatórios e limites ficam para o sprint 2. Decisões D15 a D17 |
| 2 | Motor: validação e aplicação das regras | concluído | 23/12/2026 | Sem pendências. Até o sprint 3, as linhas de stack trace e de falha do kernel saem como `NAO_RECONHECIDO`, uma a uma. Decisões D18 a D22 |
| 3 | Motor: agrupamento de linhas | concluído | 23/12/2026 | Sem pendências. `grupos`, `porRegra` e `porSeveridade` iguais ao esperado. O log real não tem stack trace nem falha do kernel: esses casos só foram testados com o exemplo e com logs montados. Decisões D23 a D26 |
| 4 | Motor: heartbeats, rajadas e relatório compacto | concluído | 23/12/2026 | Sem pendências. Saída idêntica ao esperado; 1 milhão de linhas com `-Xmx1g`. O sprint 5 precisa de uma migração para gravar o relatório em texto (D30). Decisões D27 a D31 |
| 5 | API e persistência | concluído | 23/12/2026 | Sem pendências nos critérios. No jar com `-Xmx1g`, 1 milhão de linhas em 33 s. Para o sprint 6: no OpenAPI, os campos das respostas não estão marcados como obrigatórios, então o cliente TypeScript os geraria como opcionais. A migração `V2` ainda não rodou no banco de `dados/postgres`; ela roda sozinha no próximo início. Decisões D32 a D38 |
| 6 | Interface: análises e resultados | concluído | 24/12/2026 | Sem pendências nos critérios, todos cobertos por `npm run e2e`. O passo do Playwright no CI ainda não rodou no GitHub. Explicar, Sugerir regra e a seleção de linhas em Não reconhecidos ficam para os sprints 9 e 10; o botão de reprocessar, para depois do editor. Regras e Configurações continuam vazias. Decisões D39 a D44 |
| 7 | Editor de blocos | concluído | 24/12/2026 | Sem pendências nos critérios. Ida e volta idêntica nos 22 itens do exemplo e em 500 gerados ao acaso. O editor é testado no navegador (`npm run e2e`), porque o jsdom não mede SVG. O painel de teste ao vivo fica para o sprint 8. Criar e renomear conjuntos ficou de fora. Decisões D45 a D49 |
| 8 | Teste ao vivo das regras | concluído | 24/12/2026 | Sem pendências nos critérios, todos cobertos por `npm run e2e`. A API ganhou `/analises/{id}/linhas` e `/analises/{id}/comparacao`, sem migração. O teste ao vivo não calcula rajadas nem falhas de heartbeat. A comparação só aparece ao reprocessar ou pelo endereço, não pela lista de análises. Decisões D50 a D54 |
| 9 | LM Studio: conexão e explicação | concluído | 27/12/2026 | Sem pendências nos critérios. Os automáticos estão em `npm run e2e`. Manual, pela tela e com um LM Studio em outra máquina: `gemma-4-e4b` explicou 1 linha em 24 s e `gemma-4-12b`, 2 linhas em 85 s, as duas respostas coerentes. O cancelamento só foi conferido com o servidor falso. Sugerir regra fica para o sprint 10: o limite de 180 s é apertado para modelos de 12B naquela máquina, ainda mais com novas tentativas. Decisões D55 a D60 |
| 10 | LM Studio: sugestão de regra em blocos | concluído | 29/12/2026 | Critérios automáticos atendidos, em `./mvnw verify` e `npm run e2e`. Manual: feito pelo usuário com um modelo real, com sucesso; modelo, tempo e tentativas não foram informados. Além do previsto: consulta em segundo plano e escolha das linhas de um grupo. O efeito de `reasoning_effort: none` (D57) na qualidade da sugestão ainda não foi medido. Decisões D61 a D67 |
| 11 | Relatório descritivo e entrega | cancelado | 29/12/2026 | Cancelado pelo usuário. Não impede o sprint 12 |
| 12 | Cadastro de tipos de log e logs | pendente | | Ciclo do log contínuo, sprints 12 a 16: `docs/09-log-continuo.md` |
| 13 | Recepção de páginas | pendente | | |
| 14 | Enviador remoto | pendente | | |
| 15 | Processamento contínuo | pendente | | |
| 16 | Painel de logs | pendente | | |
