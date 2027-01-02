# 8. Decisões

| # | Decisão | Motivo |
|---|---|---|
| D1 | Regras em JSON, montadas no Blockly | Pedido do projeto. Substitui o XML do logspec anterior |
| D2 | Elementos com campo `tipo` | Facilita a validação e a conversão para blocos |
| D3 | RE2/J em vez de `java.util.regex` | Tempo linear: uma regra ruim, humana ou sugerida pelo modelo, não trava o sistema |
| D4 | Quarkus 3.40 LTS em vez do 4.0 | O 4.0 saiu em 25/11/2026 com mudanças grandes (Jackson 3, Hibernate 8). O 3.40 LTS tem suporte até setembro de 2027. Migrar depois com `quarkus update` |
| D5 | Angular 21.2 + PrimeNG 21.1.x | Últimos com PrimeNG sob licença MIT. O PrimeNG 22 exige chave de licença |
| D6 | Envio manual de arquivos | Escolha do usuário. O motor recebe uma sequência de linhas, então a leitura contínua pode vir depois |
| D7 | PostgreSQL | Escolha do usuário |
| D8 | Heartbeat calculado pelo horário do log | O heartbeat é uma mensagem repetida no próprio log, e a análise é feita depois do fato |
| D9 | Sem login, só em `127.0.0.1` | Uso local por uma pessoa. Revisto no sprint 13: pode escutar na rede para receber logs, e o resto continua só local (D76) |
| D10 | Modelo recebe um schema plano | Modelos locais pequenos erram em estruturas aninhadas |
| D11 | Sem classificação por palavras soltas | No logspec anterior, "fail" em "fail Over" virava erro |
| D12 | Sem contêineres: PostgreSQL 17 embutido (`io.zonky.test:embedded-postgres`) nos testes e `./banco-local.sh` em dev | Escolha do usuário. O script usa os binários de PostgreSQL instalados na máquina (16 ou mais novo), com dados em `dados/postgres`. Em outra instalação, use `LOGSPEC_DB_URL`, `LOGSPEC_DB_USUARIO` e `LOGSPEC_DB_SENHA` |
| D13 | Quinoa 2.9.3 | Declara compatibilidade com Quarkus 3.37 ou mais novo e foi testada com o 3.40.2 em teste, dev e jar. A 4.x exige o Quarkus 4 |
| D14 | Vitest 4.0.18 | As versões 4.1.x testadas quebram o `npm install` do npm 10 ("edgesOut"). O alerta crítico do `npm audit` é do servidor da Vitest UI, que o projeto não usa |
| D15 | Subida de mais de 6 meses entre linhas é volta ao ano anterior | Linhas fora de ordem ou relógio atrasado na virada contariam dois anos. Um log com mais de 6 meses de silêncio no mesmo ano é datado errado |
| D16 | Data ou hora impossível conta como linha sem cabeçalho | A linha se junta ao evento anterior e nada se perde |
| D17 | Só `\n` separa linhas | Um `\r` solto no meio do texto não muda a numeração do arquivo original |
| D18 | `com.networknt:json-schema-validator` 2.0.8 | Última linha com Jackson 2, o do Quarkus 3.40; a 3.x exige o Jackson 3. O schema vai de `contracts/` para o classpath no build, sem cópia. Na carga, o `oneOf` dos elementos vira uma escolha pelo `tipo`: aceita os mesmos documentos e mostra só os erros do tipo escrito |
| D19 | Códigos `JSON_INVALIDO` e `SCHEMA` | A tabela só cobria as validações extras, e todo problema precisa de código |
| D20 | Âncora de `contem` não conta dentro de `opcional` nem se for só espaços | O padrão ainda casaria com quase qualquer linha |
| D21 | `REGRA_ENCOBERTA` segue a ordem em que as regras são testadas, sem as inativas | Uma regra de prioridade alta encobre outra que está antes dela na lista |
| D22 | JSON de regras com no máximo 100 níveis de aninhamento | Com 400 `opcional` aninhados, a validação pelo schema estourava a pilha. O limite permite mais de 40 |
| D23 | Passado o `maxLinhas`, o excedente de `continuacao` forma um novo grupo e o de `inicio_fim` vira eventos avulsos | Só um `inicio` abre um grupo do kernel. Nenhuma linha se perde nos dois casos |
| D24 | Variável da regra vence a de mesmo nome da continuação | A regra é a escolha mais específica do usuário |
| D25 | Linha sem cabeçalho do syslog conta no grupo, mas não captura campos nem forma um grupo | Não se sabe a origem dela. Um registro nunca é dividido, então o grupo pode passar um pouco de `maxLinhas` |
| D26 | Um recuo do relógio maior que o intervalo também fecha o grupo, e cada host é medido pelo próprio relógio | Sem isso, um recuo de 1 hora seguraria 1 hora de eventos em memória, e hosts com relógios diferentes partiriam os grupos uns dos outros |
| D27 | `nunca_ocorreu` é uma falha só, com `chave` vazia | Sem ocorrência não se sabe o host nem a chave. Avisar por host acusaria máquinas que nem rodam o programa |
| D28 | `atraso_no_inicio` e `nao_voltou` usam o menor e o maior horário da série | Um ajuste de relógio não gera falha falsa. Em troca, se o relógio voltar e a tarefa parar logo depois, a falha só aparece quando o log passar do horário antigo |
| D29 | Listas do relatório com no máximo 1.000 itens, e o que faltou em `cortados` | Um log grande pode ter centenas de milhares de não reconhecidos. Nada é cortado em silêncio |
| D30 | O relatório em texto é gerado ao fim da análise, a partir do resultado em memória | O JSON esperado não tem as frases das regras `listar`. No sprint 5, o texto precisa ser gravado com a análise, em uma migração nova |
| D31 | `analisar` roda antes de iniciar o Quarkus | O Flyway e o banco iniciariam junto com o aplicativo, e a linha de comando não precisa deles |
| D32 | O nome do conjunto é o `nome` do JSON de regras | Dois nomes poderiam se contradizer, e o JSON é o que vale |
| D33 | A tabela `analise` é a fila; no reinício, só as `PROCESSANDO` falham | As que estavam em `NA_FILA` não chegaram a começar, e os arquivos estão no disco |
| D34 | Uma transação por análise, com JDBC para os eventos | Uma falha não deixa resultado pela metade. O Hibernate não agrupa inserções em tabelas com `identity` |
| D35 | Análises reprocessadas compartilham os arquivos | Não copia centenas de MB. O arquivo sai do disco com a última análise que o usa |
| D36 | `GET /heartbeats` traz o resumo de cada série, não cada ocorrência | Basta para a linha do tempo. A lista completa passaria de 10 MB em um log grande |
| D37 | Linha com mais de 1 MB é recusada no envio | Um `.gz` pequeno com uma linha de 2 GB passaria pelo limite de tamanho e esgotaria a memória |
| D38 | O caractere nulo vira `�` na limpeza do motor | O PostgreSQL não o aceita, e ele é comum em logs depois de uma queda de energia. Nas regras, é erro de validação |
| D39 | Cliente TypeScript com `ng-openapi-gen` 1.1.1, gerado de `contracts/openapi.json` e fora do Git | Compila sem subir o backend. O `OpenApiTest` acusa a cópia desatualizada |
| D40 | No OpenAPI, todo campo de resposta é obrigatório, menos os listados em `CamposObrigatorios` | A API não escreve campos nulos. Um teste confere as respostas reais |
| D41 | `GET /analises/{id}/nao-reconhecidos` agrupa no banco, por processo | O relatório guarda só 1.000 não reconhecidos, e agrupar na tela daria contagens erradas |
| D42 | O horário do log é tratado como texto na interface | Passar por `Date` aplicaria o fuso e o horário de verão do navegador |
| D43 | Botão de excluir na lista de análises, com confirmação | Sem ele, os arquivos enviados só sairiam do disco pela API |
| D44 | Playwright 1.66.1 (`npm run e2e`) contra o jar, com banco e pasta temporários e portas próprias; `@types/node` só para os tipos | Testa o que será usado, sem tocar em `dados/` nem no `quarkus:dev`. Fica fora do `./mvnw verify`, que não precisa de navegador |
| D45 | `blockly` e `@blockly/field-multilineinput` 13.5.1, com ícones servidos pelo aplicativo | O campo de várias linhas saiu do núcleo do Blockly, e `um_de` tem um valor por linha. Por padrão, os ícones viriam de um site do Google |
| D46 | `block.data` guarda o que o bloco não mostra, como um campo opcional escrito com o valor padrão | Sem isso, a ida e volta mudaria o JSON de itens que o usuário só abriu |
| D47 | Bloco solto e condição repetida impedem salvar | Não têm lugar no JSON e sumiriam em silêncio |
| D48 | Mudar um `id` não altera as referências a ele | A mudança ficaria escondida em outros itens. A validação aponta cada uma |
| D49 | A tela Regras não cria nem renomeia conjuntos | Escolha do usuário no sprint 7. Pela API, isso já é possível. **Substituída em parte por D73:** criar já dá |
| D50 | As linhas para teste são lidas do arquivo enviado, por `GET /analises/{id}/linhas` | O banco guarda o texto sem o cabeçalho do syslog e sem as cores, e o teste precisa da linha inteira |
| D51 | `/regras/testar` recebe a regra em edição e diz onde ela casa mas perde | Só com a vencedora, o usuário não saberia se a regra dele está errada ou se outra veio antes |
| D52 | A análise a comparar fica no endereço (`?comparar=`), e não no banco | Dispensa migração e sobrevive a recarregar a página. Em troca, ao abrir a análise pela lista, a comparação não aparece |
| D53 | A comparação casa os eventos por arquivo e primeira linha | Os arquivos são os mesmos. Comparar mensagens confundiria eventos iguais em horários diferentes |
| D54 | Blocos com escala inicial de 0,8 | Com três painéis em 1280 px, a regra inteira ainda cabe na área de trabalho |
| D55 | Cliente do LM Studio com o `HttpClient` do Java | Não precisa de dependência nova, e cancelar fecha a conexão. O limite de tempo é nosso, porque o do `HttpRequest` só vale até os cabeçalhos |
| D56 | A API só consulta o endereço gravado, e testar a conexão grava antes | Um endereço avulso no pedido deixaria qualquer página usar o servidor para alcançar outras máquinas |
| D57 | Todo pedido vai com `reasoning_effort: "none"` | Medido no LM Studio com um modelo de 12B: 205 s com raciocínio, acima do limite, e 50 s sem. Um modelo que não raciocina aceitou o campo. Rever no sprint 10 se a sugestão de regra errar muito |
| D58 | O pedido de explicação leva ids de eventos, e o modelo não recebe host nem horário | O texto vem do banco, já limpo, e não ajudam a explicar. O LM Studio pode estar em outra máquina |
| D59 | Limite de 40 linhas e 8.000 caracteres por explicação | Cabe, com a resposta, em um contexto de poucos milhares de tokens. O que fica de fora é dito na tela |
| D60 | O botão Explicar existe também no detalhe do evento | Um stack trace já reconhecido não aparece em Não reconhecidos |
| D61 | Sugestão em segundo plano, com a tela perguntando se terminou, e só em memória | Pedido do usuário. Três tentativas passam do tempo que o navegador espera. Nada vai para o banco sem o usuário salvar |
| D62 | Uma sugestão por vez | Um modelo local atende mal dois pedidos juntos |
| D63 | O usuário escolhe as linhas do grupo e qual é a primeira; o servidor monta o agrupamento | Pedido do usuário. Só ele sabe o que é um grupo, e o motor confere o resultado |
| D64 | A sugestão é testada na versão mais nova das regras, e não na da análise | É nela que a regra será salva |
| D65 | Padrão sem texto fixo é erro na sugestão, embora valha em uma regra escrita à mão | Casaria com quase tudo, e o modelo tende a isso quando erra |
| D66 | O erro devolvido ao modelo não cita o log, e as mensagens que falharam vão em um bloco de dados | O log não pode virar instrução em uma nova tentativa |
| D67 | Os modelos prontos do servidor vêm do conjunto de exemplo; os da tela são uma cópia conferida por teste | Evita que os dois se afastem |
| D68 | O relatório descritivo parte do JSON do relatório compacto, e não do texto dele | O texto cita mensagens não reconhecidas, e o modelo não deve receber linhas do log. Serve também para análises antigas |
| D69 | O tipo de log aponta para um conjunto de regras existente, e vale a versão mais nova (P3) | Aproveita o editor e o histórico |
| D70 | Log contínuo em tabelas próprias, sem mexer em `analise` e `evento` (P4) | As análises não correm risco |
| D71 | Uma chave de envio por log, com 256 bits aleatórios. O banco guarda só o SHA-256, e trocar a chave invalida a antiga na hora (P8, sem o filtro por origem, que é do sprint 13) | Uma chave que vaza dá acesso a um log só, e é trocada sem afetar os outros |
| D72 | O nome do log distingue máquinas com o mesmo nome e o mesmo arquivo; só o par máquina e nome é único. O nome aceita só letras sem acento, números, `.`, `-` e `_` | Pedido do usuário: `syslog_atanasio` e `syslog_patioestacao` são ambos o syslog de uma `orangepi`. O nome vira nome de arquivo e parte de um comando na máquina |
| D73 | A tela Regras cria conjuntos, vazios ou copiados da última versão salva de outro. Renomear continua só pela API | Cada tipo de log precisa do seu |
| D74 | Erro de cadastro traz `campo` no Problem Details, separado de `erros[]` | `erros[]` tem códigos da validação de regras, que não servem para um cadastro |
| D75 | O marcador do envio tem arquivo, posição e data, e fica no servidor, gravado na mesma transação das linhas (P1 e P2) | 30% das linhas do log real dividem o segundo com outra, então só a data não basta. Guardá-lo com as linhas impede perda e repetição quando a resposta se perde |
| D76 | De outra máquina, só `/api/recepcao/` responde (o filtro de P8). "Outra máquina" é tudo o que não chega por loopback, pelo endereço da conexão | Escolha do usuário: as telas são usadas só no servidor, em `http://localhost:8080`. Não há login que proteja o resto |
| D77 | O ano de cada linha recebida vem da linha anterior. `dataReferencia` só é obrigatória no primeiro envio e, depois, não pode contradizer o marcador | O servidor já sabe a data da última linha, e dois valores diferentes esconderiam um erro do enviador |
| D78 | As linhas do log contínuo são gravadas como vieram, também as em branco | A contagem pode ser conferida com a do arquivo, e regras novas podem ser aplicadas ao original |
| D79 | `evento_continuo` não copia as linhas nem o texto | `linha_log.evento_id` já leva a eles, e o log cresce sem limite |
| D80 | Enviador em projeto separado, em `enviador/`, compilado com `release 11` (P9) | As máquinas usam Java 12, que roda esse jar. O 11 é o primeiro com o `HttpClient`, e o jar também serve em versões mais novas |
| D81 | Só o `jackson-core` dentro do jar do enviador (P10) | Escreve e lê o pouco JSON que há, e o jar fica com 600 KB. Escrevê-lo à mão convida a erro com texto de log |
| D82 | O primeiro envio inclui todos os arquivos rotacionados (P11) | Escolha do usuário: guardar o máximo de histórico disponível |
| D83 | O enviador manda a linha inteira, sem interpretar (P12). Uma com mais de 1 MB vai dividida em pedaços, com aviso | Escolha do usuário: o servidor a recusaria para sempre. Depois de uma queda de energia, um bloco de zeros pode ficar colado à linha seguinte, e cortá-lo a perderia. A contagem no servidor fica maior que a do arquivo |
| D84 | Um arquivo rotacionado só é dado como terminado quando um mais novo já tem uma linha completa | Logo depois da rotação, o programa que grava o log ainda escreve no arquivo antigo |
| D85 | Sem o arquivo do marcador, o envio recomeça na primeira linha com data igual ou posterior a `dataUltimaLinha` | Repetir linhas do mesmo segundo é melhor que perdê-las |
| D86 | Os testes de integração do enviador ficam em `enviador/` e rodam o jar contra o `quarkus-run.jar` | É o que roda de verdade, dos dois lados. Exige `./mvnw package` na raiz antes |
| D87 | Campo opcional `rotacionados`, com outra pasta onde procurar os arquivos antigos. Sem ele, há um aviso se `/var/log.hdd` tiver algum | Visto na máquina real: o Armbian deixa `/var/log` na memória, copia-o para `/var/log.hdd`, faz a rotação lá e esvazia o original |
| D88 | Um grupo aberto fica pendente no banco, e não em memória (P5). Cada lote é uma transação, com o log travado | Sobrevive a um reinício e o resultado não depende das páginas. A trava impede receber, reprocessar ou excluir no meio de um lote |
| D89 | Um grupo aberto há 10 minutos sem páginas é fechado (P6). A verificação, de minuto em minuto, usa uma thread do JDK | Uma máquina que travou não manda a linha seguinte. Não é preciso a extensão de agendamento do Quarkus |
| D90 | Uma regra nova só vale para linhas novas, até o usuário reprocessar um período (P7) | Reprocessar meses de log sem pedido seria lento e mudaria resultados já vistos |
| D91 | Na releitura, as linhas já processadas passam pelo motor só para marcar o tempo | Reler só as pendentes, como estava proposto, mudava o resultado conforme o corte das páginas |
| D92 | No log contínuo, uma linha em branco fica com o evento da anterior, assim como uma sem cabeçalho que chega depois de ele ser fechado | Escolha do usuário: como `SEM_REGRA`, encheriam o filtro que serve para achar regras faltando |
| D93 | No agrupamento, o relógio de outro host conta desde a primeira linha dele depois da última do grupo. Antes, uma linha com o mesmo horário da anterior daquele host era ignorada | O resultado dependia do que veio antes do grupo. Só muda análises com mais de um host no mesmo log |
| D94 | O reprocessamento abrange um trecho contínuo do log, pela ordem de chegada, e fecha os grupos no fim dele | Escolher linhas só pelo horário partiria eventos quando o relógio da máquina volta |
| D95 | As linhas de um log são lidas em páginas de no máximo 24 horas. A API recusa um pedido maior, e a tela divide o período escolhido | Escolha do usuário. Também limita o que um filtro de texto precisa ler |
| D96 | A legenda conta o período inteiro e ignora os filtros de situação, severidade e texto | A soma das três situações é sempre o total do período |
| D97 | Nenhum índice novo para o painel. A consulta separa primeiro o período (`with ... as materialized`) e só depois ordena | Pela ordem de chegada, o PostgreSQL percorria o log desde o começo: 0,7 s em vez de 0,02 s, com 5 milhões de linhas. Um índice com a situação ocuparia mais espaço sem ganho que se note |
| D98 | O teste com 5 milhões de linhas roda em todo `./mvnw verify` | Só com esse volume o plano ruim aparece. Custa cerca de 1 minuto e 1,6 GB de disco, apagados no fim |
| D99 | A cópia de segurança é um script com `pg_dump` e `tar`. A restauração exige um banco vazio | Funciona com o aplicativo parado e não pode apagar dados por engano. Os arquivos são copiados antes e depois do banco, para nenhuma análise ficar sem o dela |
| D100 | No log contínuo, a API do assistente identifica um evento pelo número da primeira linha, e não pelo id | O id muda quando o período é reprocessado e deixa de seguir a ordem do log, de que o agrupamento depende |
| D101 | Explicar e Sugerir regra usam o mesmo código para análises e logs: só muda a fonte dos eventos | Duas cópias se afastariam. A tela Linhas sem regra é a lista de Não reconhecidos com outra origem |
| D102 | Salvar uma regra vinda do log não reprocessa nada sozinho. A tela mostra o link de volta ao período | Mantém a D90: quem decide quando mudar resultados antigos é o usuário |
| D103 | Os vizinhos de uma linha são procurados só nas 2.000 linhas de cada lado | Um processo raro faria a busca percorrer o log inteiro |
| D104 | A análise de um período do log copia as linhas para um arquivo, leva todas, sem os filtros, e usa a versão mais nova das regras | Usa o mesmo caminho de um arquivo enviado e não muda se o log mudar. Sem todas as linhas, heartbeats e rajadas dariam resultados errados |
| D105 | Os números da barra lateral da tela Log não se atualizam sozinhos, só ao abrir a tela e pelo botão Atualizar | São do log inteiro: a cada 5 segundos, recontariam todas as linhas de todos os logs |
| D106 | A página inicial é a tela Log, no primeiro log, em ordem alfabética, que já recebeu linhas | Escolha do usuário. O mais recente mudaria a cada envio, com várias máquinas |
| D107 | O relatório descritivo vai com `reasoning: "on"`; os outros pedidos continuam com `reasoning_effort: "none"` (D57) | Pedido do usuário. Medido no LM Studio com `gemma-4-12b`, em `/v1/chat/completions`: `reasoning_effort` recusa `on` e `off`; `reasoning: "on"` é aceito, e o modelo raciocina; `reasoning: "off"` é aceito e ignorado. Com o log de exemplo, o relatório levou 405 s no `gemma-4-12b` e 183 s no `gemma-4-e4b`, que errou ao dizer que um heartbeat voltou. O limite, antes de 15 minutos, passou a 50 por escolha do usuário |
| D108 | O relatório descritivo roda em segundo plano, um por vez, com o andamento em memória | Com raciocínio, a espera é longa demais para prender o usuário na tela. Segue o modelo da sugestão de regra, sem migração |

## Pontos de atenção

- **Prazo do Angular 21:** as correções de segurança acabam em junho de 2027. Antes disso, escolher entre a licença do PrimeNG 22 (há uma gratuita com limites de tamanho e receita), uma continuação livre do PrimeNG 21 ou outra biblioteca.
- **Quinoa:** compatibilidade confirmada no Sprint 0 (D13). Plano B, se um dia falhar: gerar o Angular com o `frontend-maven-plugin` e copiar para `META-INF/resources`.

## Ideias para depois

Syslog pela rede, alertas externos, comparação entre dias, agrupamentos sugeridos pelo modelo, importação dos `.logspec.xml` antigos.
