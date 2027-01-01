# 7. Interface

Angular 21 com componentes PrimeNG 21, tema Aura, claro e escuro, em português. O seletor **Tema**, no menu, oferece Sistema (o padrão), Claro e Escuro, e a escolha fica guardada no navegador. Pensada para telas a partir de 1280 px.

A página inicial é a tela **Log**, aberta no primeiro log, em ordem alfabética, que já recebeu linhas. Sem nenhum log, ela diz onde cadastrar. O menu tem Log, Análises, Regras e o grupo **Configurações**, com Sumário dos logs, Tipos de log, Cadastro de logs, Nova análise e Configurações do LLM.

| Tela | Conteúdo | Componentes principais |
|---|---|---|
| **Análises** | Lista com situação, período e contagem por severidade; botões "Nova análise" e excluir, com confirmação | `p-table`, `p-tag` |
| **Nova análise** | Envio de arquivos com ordem ajustável, data de referência, conjunto e versão | `p-fileupload`, `p-datepicker`, `p-select` |
| **Resultado** | Abas Resumo, Eventos, Heartbeats, Não reconhecidos | `p-tabs`, `p-table` com carregamento sob demanda |
| **Sumário dos logs** | Os logs das máquinas, com período guardado, último recebimento e linhas em cada situação | `p-table`, `p-tag` |
| **Log** | Linhas de um período, com filtros, legenda, detalhe do evento e Reprocessar período | `p-table` com carregamento sob demanda, `p-dialog` |
| **Linhas sem regra** | Mensagens do período de um log que nenhuma regra reconheceu, com Explicar e Sugerir regra | A mesma lista de Não reconhecidos |
| **Regras** | Itens à esquerda, Blockly no centro, teste ao vivo à direita | `p-splitter`, `p-listbox` |
| **Tipos de log** | Cadastro: nome, descrição e conjunto de regras | `p-table`, `p-dialog`, `p-select` |
| **Cadastro de logs** | Nome, máquina, arquivo e tipo de cada log. Mostra a chave de envio uma vez | `p-table`, `p-dialog`, `p-select` |
| **Configurações do LLM** | Endereço do LM Studio, modelo e teste de conexão. Avisa quando o nome do modelo indica menos de 7 bilhões de parâmetros | `p-inputtext`, `p-select` |

## Detalhes

- **Análises e Resultado** se atualizam sozinhas enquanto houver análise na fila ou em processamento.
- **Resumo:** primeiro o que exige atenção (críticos, heartbeats interrompidos, rajadas), depois os números.
- **Relatório do modelo:** no Resumo, entre o que exige atenção e os números. O último gerado fica gravado e aparece mesmo com o LM Studio desligado. Sair da tela cancela a geração.
- **Eventos:** grupos mostram a quantidade de linhas e abrem o stack trace completo em fonte monoespaçada.
- **Heartbeats:** uma linha do tempo por série. Barra contínua quando está normal, buraco vermelho na falha, cinza quando `logSemLinhas`. Cada buraco também aparece em uma tabela, para não depender só de cor.
- **Não reconhecidos:** mensagens parecidas agrupadas (números trocados por `#`), da mais frequente para a menos. O usuário marca linhas e escolhe **Explicar** ou **Sugerir regra**.
- **Explicar:** a resposta aparece na própria tela, como texto, com o aviso de que pode ter erros. Durante a espera dá para usar o resto da tela ou cancelar. O botão existe também no detalhe do evento.
- **Sugerir regra:** uma janela pergunta se as mensagens são do mesmo tipo ou de um mesmo grupo. A espera mostra a tentativa e pode ser cancelada. A sugestão abre na tela Regras (`?sugestao=`), sem salvar, com as linhas no teste ao vivo e um aviso do que conferir.
- **Reprocessar:** no Resultado, analisa os mesmos arquivos com outra versão das regras, por padrão a mais nova. A análise nova abre com a comparação dos não reconhecidos, que fica no endereço (`?comparar=`).
- **Regras:** botão "Salvar" cria versão, com comentário opcional. Sair com mudanças não salvas pede confirmação. O histórico abre uma versão antiga só para leitura; "Usar esta versão" a traz para a edição.
- **Novo conjunto:** na tela Regras, cria um conjunto vazio ou copiado da última versão salva de outro, e já o abre. Fica desabilitado enquanto houver mudanças por salvar.
- **Chave de envio:** aparece ao cadastrar o log e ao trocar a chave, em uma janela que só fecha pelo botão. Traz o arquivo de configuração, o comando e a linha do cron. O endereço do servidor é digitado ali e não fica gravado.
- **Log, barra lateral:** à esquerda, os logs disponíveis, com máquina, total de linhas, linhas sem regra, linhas a processar e último recebimento, sempre do log inteiro. Escolher um abre o último dia dele, sem os filtros. Os números se atualizam ao abrir a tela e pelo botão Atualizar. Em tela estreita, a lista fica em cima.
- **Log, período:** sem período no endereço, abre o último dia que tem linhas. Um período longo é lido em páginas de no máximo 24 horas, a partir da data inicial. Período, página de 24 horas e filtros ficam no endereço (`?de=`, `?ate=`, `?pagina=`, `?situacao=`, `?severidade=`, `?texto=`). O segundo final entra inteiro, com as frações.
- **Log, legenda:** cor, ícone e texto, com a contagem do período inteiro. Os filtros de situação, severidade e texto não mudam a legenda: valem para as linhas da página aberta, com um total à parte.
- **Log, linhas por severidade:** abaixo da legenda, a contagem do período em cada severidade. Conta linhas, e não eventos: um stack trace de 20 linhas soma 20. As linhas sem evento aparecem como "Sem severidade", então a soma é a mesma da legenda.
- **Log, Criar análise do período:** cria uma análise com todas as linhas do período mostrado, sem os filtros, e abre o resultado dela. Não pede confirmação, porque não muda nada no log.
- **Log, atualização:** a cada 5 segundos, enquanto o período tiver linhas não processadas. Fora isso, pelo botão Atualizar.
- **Reprocessar período:** vale para o período inteiro, e não só para as 24 horas da tela. Pede confirmação e depois mostra o período alargado.
- **Linhas sem regra:** abre pelo botão **Criar regras para as linhas sem regra**, na legenda do Log, e mantém o período no endereço (`/logs/{id}/sem-regra?de=&ate=`). Funciona como Não reconhecidos. Depois de salvar a regra sugerida, a tela Regras mostra um link de volta ao log, no mesmo período, para reprocessá-lo.
- **Cadastros:** o erro aparece no campo que a API recusou.

O Blockly é carregado só na tela Regras. Os componentes PrimeNG ficam nas telas e em `app/compartilhado`; serviços e conversões não dependem deles, para facilitar uma troca futura.
