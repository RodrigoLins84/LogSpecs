# 6. API e banco

## Banco

`contracts/banco.sql` é a migração `V1`. Mudanças posteriores entram como novas migrações do Flyway. Os eventos são gravados em lotes de 1.000, em uma transação por análise: ou fica o resultado inteiro, ou nada.

A `V2` acrescenta `analise.relatorio_texto` e `evento.linhas` (os números das linhas do grupo), troca `analise.relatorio` para `json`, que guarda a ordem das distribuições, e `ocorrencias_perdidas` para `bigint`.

A `V3` acrescenta a `analise` quem escreveu o relatório descritivo, quando, e se ele foi cortado.

A `V4` cria `tipo_log` e `log_maquina`, do log contínuo (`09-log-continuo.md`). Não mexe nas tabelas das análises.

A `V5` cria `linha_log` e `evento_continuo`, com as linhas recebidas das máquinas e os eventos achados nelas.

`evento.texto` tem uma linha por linha do log, sem o cabeçalho do syslog, na ordem de `evento.linhas`.

Salvar regras cria sempre uma versão nova. Uma análise aponta para a versão usada, então resultados antigos continuam explicáveis.

O nome do conjunto é o campo `nome` das regras. Salvar com outro nome renomeia o conjunto. Se não houver nenhum conjunto ao iniciar, o aplicativo cria o de `examples/orangepi.regras.json`.

## Fila

As análises rodam uma por vez, na ordem de chegada. A fila é a própria tabela `analise`. Ao iniciar, as que estavam em `PROCESSANDO` viram `FALHOU`, com o motivo, e as que estavam em `NA_FILA` continuam na fila.

## API

Base `/api`, JSON, documentada com OpenAPI. O cliente TypeScript é gerado de `contracts/openapi.json`, antes de cada `npm start`, `build`, `test` e `lint`. Se a API mudar, o `OpenApiTest` falha até a cópia ser atualizada com `target/openapi.json`.

| Método e caminho | Função |
|---|---|
| `GET /conjuntos` · `POST /conjuntos` | Lista e cria conjuntos. Criar já grava a versão 1 |
| `GET /conjuntos/{id}/versoes` · `GET /conjuntos/{id}/versoes/{n}` | Histórico |
| `POST /conjuntos/{id}/versoes` | Salva nova versão. Recebe `versaoBase`; responde 409 se ela não for a atual |
| `POST /regras/validar` | Valida sem salvar. O corpo é o próprio JSON de regras; responde 200 mesmo com erros |
| `POST /regras/testar` | Aplica regras a até 500 linhas; devolve eventos, campos, regra vencedora e `destaques`: a posição de cada campo na linha já sem cores ANSI, em unidades UTF-16. Com `regra`, o id da que está em edição, diz também onde ela casa mas outra vence |
| `POST /regras/sugerir-heartbeat` | Intervalo e tolerância sugeridos para uma regra em uma análise, com o menor e o maior intervalo medidos e quantos passariam do limite. Responde 422 se não houver repetições suficientes |
| `POST /analises` | Envio `multipart`: arquivos, versão das regras, data de referência. Responde 202 |
| `GET /analises` · `GET /analises/{id}` · `DELETE /analises/{id}` | Lista, situação e exclusão. Os arquivos saem com a última análise que os usa. Excluir uma análise em `PROCESSANDO` responde 409 |
| `POST /analises/{id}/reprocessar` | Nova análise dos mesmos arquivos com outra versão das regras. Os arquivos são compartilhados, não copiados |
| `GET /analises/{id}/eventos` | Página com filtros: severidade, categoria, regra, processo, período, texto, só não reconhecidos. `pagina` a partir de 0 e `tamanho` de 1 a 200 |
| `GET /analises/{id}/eventos/{eventoId}` | Detalhe com todas as linhas do grupo |
| `GET /analises/{id}/eventos/{eventoId}/vizinhos` | Eventos próximos com o mesmo host, processo e PID, para escolher as linhas de um grupo |
| `GET /analises/{id}/nao-reconhecidos` | Página de mensagens não reconhecidas, agrupadas por processo e com os números trocados por `#`, da mais frequente para a menos. Cada grupo aponta para um evento de exemplo |
| `GET /analises/{id}/linhas` | Linhas originais dos primeiros eventos, para testar regras: até 500, lidas do arquivo enviado. Filtros `texto` e `naoReconhecidos` |
| `GET /analises/{id}/comparacao?com={outra}` | Não reconhecidos que saíram e entraram em relação a outra análise. Um evento é o mesmo se começa na mesma linha. Responde 422 se os arquivos não forem os mesmos |
| `GET /analises/{id}/relatorio` | Relatório compacto; `?formato=texto` para a versão em texto |
| `GET /analises/{id}/heartbeats` | Para a linha do tempo: por série, primeira e última ocorrência, quantidade e falhas |
| `POST /analises/{id}/relatorio-descritivo` | Função 3, em segundo plano: gera com o modelo e grava na análise, no lugar do anterior. Sai em `relatorioDescritivo`, no `GET /analises/{id}`. Responde 202; 409 se já houver um em andamento ou sem modelo escolhido |
| `GET /analises/{id}/relatorio-descritivo` | `NENHUM`, `EM_ANDAMENTO`, `PRONTO`, com o relatório, ou `FALHOU`, com o erro. Fica em memória por 1 hora |
| `DELETE /analises/{id}/relatorio-descritivo` | Cancela, fechando a conexão com o LM Studio. O relatório gravado continua |
| `GET /tipos-de-log` · `POST /tipos-de-log` · `PUT /tipos-de-log/{id}` · `DELETE /tipos-de-log/{id}` | Tipos de log: nome, descrição e conjunto de regras. Excluir um tipo em uso responde 409 e diz quais logs o usam |
| `GET /logs` · `POST /logs` · `PUT /logs/{id}` · `DELETE /logs/{id}` | Logs das máquinas: nome, máquina, caminho do arquivo e tipo. Criar devolve a `chave` de envio, que não aparece em mais nenhuma consulta |
| `GET /logs/resumo` · `GET /logs/{id}` | Período guardado de cada log e, no resumo, quantas linhas há em cada situação |
| `GET /logs/{id}/contagem?de=&ate=` | Quantas linhas do período há em cada situação. O período pode ter qualquer tamanho, e os dois extremos entram |
| `GET /logs/{id}/contagem-por-severidade?de=&ate=` | O mesmo, pela severidade do evento de cada linha. As sem evento vêm em `semSeveridade` |
| `GET /logs/{id}/linhas?de=&ate=` | Linhas de no máximo 24 horas, na ordem de chegada. Filtros `situacao` e `severidade`, que podem se repetir, e `texto`. A severidade é a do evento: com esse filtro, linhas sem evento ficam de fora. `pagina` a partir de 0 e `tamanho` de 1 a 500. O texto vem sem cores e cortado em 2.000 caracteres |
| `GET /logs/{id}/linhas/{numero}` | Uma linha inteira e o evento dela, com até 1.000 linhas do grupo |
| `GET /logs/{id}/linhas/{numero}/vizinhos` | Como os vizinhos de uma análise, entre as 2.000 linhas de cada lado. Cada evento vem com o número da primeira linha |
| `GET /logs/{id}/sem-regra?de=&ate=` | Mensagens do período que nenhuma regra reconheceu, agrupadas como em `nao-reconhecidos`. `exemploId` é um número de linha. O período pode ter qualquer tamanho |
| `POST /logs/{id}/chave` | Troca a chave e devolve a nova. A antiga deixa de valer na hora |
| `POST /logs/{id}/reprocessamento` | Apaga os eventos de um período (`de` e `ate`, inclusive) e aplica de novo as regras, na versão mais nova. Responde 202 com o período alargado e o número de linhas |
| `POST /logs/{id}/analises` | Cria uma análise com as linhas de um período (`de` e `ate`, inclusive), copiadas para um arquivo, na versão mais nova das regras do tipo. Responde 202 com a análise na fila; 422 se não houver linhas e 413 se passarem do limite de um arquivo |
| `POST /recepcao/paginas` · `GET /recepcao/marcador` | Recebe até 1.000 linhas de uma máquina e diz até onde o envio chegou. Pede `Authorization: Bearer` com a chave do log. São os únicos endereços que respondem a outras máquinas; o resto responde 403 (`09-log-continuo.md`) |
| `GET /assistente/configuracao` · `PUT /assistente/configuracao` | Endereço do LM Studio e modelo, na tabela `configuracao`. Gravar não testa a conexão |
| `GET /assistente/modelos` | Modelos do endereço gravado; é o teste de conexão. Responde 502 sem conexão e 504 se demorar, com o que fazer em `detail` |
| `POST /assistente/explicar` | Função 1. Recebe `analiseId` ou `logId` e de 1 a 40 `eventos`. Com `logId`, cada evento é o número de uma linha dele. Responde 409 sem modelo escolhido, 502 e 504 como acima |
| `POST /assistente/sugestoes` | Função 2, em segundo plano. Recebe `analiseId`, ou `logId` com o período `de` e `ate`, os `eventos` e, para um grupo novo, `primeira`. Responde 202 com o `id`; 409 se já houver uma em andamento ou sem modelo escolhido |
| `GET /assistente/sugestoes/{id}` | `EM_ANDAMENTO`, `PRONTA` ou `FALHOU`, a tentativa atual e, no fim, a regra. Fica em memória por 1 hora |
| `DELETE /assistente/sugestoes/{id}` | Cancela, fechando a conexão com o LM Studio, ou descarta |

Erros seguem o formato Problem Details (RFC 9457), com `erros[]` quando houver validação de regras e `campo` quando o problema for de um campo só, nos cadastros. Campo desconhecido ou repetido no pedido é erro. As consultas de resultado respondem 409 enquanto a análise não estiver `CONCLUIDA`.

## Cuidados

- Nome do arquivo enviado é só rótulo. No disco, o nome é um UUID, dentro de `dados/arquivos`.
- O limite de 200 MB vale também para o conteúdo descompactado do `.gz`, multiplicado por 10. O conteúdo é contado durante a leitura e nunca vai para o disco.
- Um envio pode ter até 1 GB, somando os arquivos. Acima disso o servidor corta a conexão com 413, sem Problem Details. Uma linha com mais de 1 MB é recusada: na análise, ela ficaria inteira na memória.
- O endereço do LM Studio aceita só `http` e `https`, sem usuário, senha, `?` ou `#`, e sem seguir redirecionamentos.
