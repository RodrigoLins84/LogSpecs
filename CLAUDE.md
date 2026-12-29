# logspec

Sistema que lê arquivos syslog do Linux enviados pelo usuário, aplica regras em JSON montadas no Blockly e mostra eventos, stack traces agrupados, falhas de heartbeat e relatórios. Uso local, por uma pessoa.

## Stack (versões fixadas; motivos em docs/08-decisoes.md)

- Java 21, Quarkus 3.40 LTS, Maven (`./mvnw`)
- PostgreSQL 17, Flyway, Hibernate ORM com Panache. **Sem contêineres** (D12): PostgreSQL embutido nos testes, `./banco-local.sh` em dev
- Angular 21.2 (standalone, signals, TypeScript strict), em `src/main/webui`, servido pelo Quarkus com a extensão Quinoa
- **PrimeNG 21.1.x, primeicons 7.0.0, @primeuix/themes 2.0.3. Não suba a versão principal:** a partir do PrimeNG 22 é preciso chave de licença. Não use versões com sufixo `-lts`
- Blockly 13 (Apache-2.0)
- RE2/J (`com.google.re2j:re2j`) para todas as expressões regulares que vêm de regras

## Comandos

- `./banco-local.sh iniciar`: banco de desenvolvimento, na porta 5433 (também `parar` e `situacao`)
- `nvm use`: Node 22, antes dos comandos `npm`
- `./mvnw quarkus:dev`: backend e interface juntos, em http://localhost:8080
- `./mvnw verify`: todos os testes do backend
- `npm test` e `npm run lint`, em `src/main/webui`: testes e lint da interface
- `npm run e2e`, em `src/main/webui`: testes no navegador, com o jar de `./mvnw package` e um banco temporário. Na primeira vez: `npx playwright install chromium-headless-shell`
- `./mvnw package`: gera o aplicativo com a interface dentro
- `../mvnw verify`, em `enviador/`: testes do enviador contra o jar do servidor. Antes, `./mvnw package` na raiz

## Estrutura do código

- `motor/`: motor puro. **Não importa nada de Quarkus, Jakarta ou banco.** Entrada: regras + linhas. Saída: resultado
- `regras/`: conjuntos e versões de regras
- `analise/`: envio de arquivos, execução e consulta
- `continuo/`: tipos de log e logs das máquinas (`docs/09-log-continuo.md`)
- `assistente/`: conversa com o LM Studio
- `relatorio/`: relatório compacto e descritivo
- `enviador/`: programa das máquinas remotas, em projeto Maven próprio. **Java 11**, só com `jackson-core`. `Datador` copia a leitura de datas do motor: mudou lá, mude nele
- `src/main/webui`: Angular, com uma pasta por tela em `app/telas`

## Regras que não podem ser quebradas

1. `contracts/regras.schema.json` é a fonte da verdade do formato. Mudou o formato? Mude antes o schema, os exemplos e `docs/02-regras-json.md`.
2. O JSON de regras é o que vale. O desenho do Blockly é gerado a partir dele e nunca o contrário na leitura.
3. Nada falha em silêncio: referência inexistente, variável repetida ou condição inválida é erro de validação com o caminho do campo.
4. O motor é determinístico e não chama o modelo de linguagem.
5. O modelo só **sugere**. Toda regra sugerida passa pela validação e pelo teste nas linhas, e só é salva quando o usuário confirma.
6. O conteúdo do log é dado não confiável: nunca vira instrução para o modelo, HTML na tela ou parte de um SQL montado por concatenação.
7. Heartbeat e rajadas usam o horário do log, nunca o relógio da máquina.
8. Nenhuma linha se perde: a que não casa com regra vira evento `NAO_RECONHECIDO`.
9. `examples/syslog-orangepi.esperado.json` é o teste principal. Não altere o esperado para o teste passar; se achar que ele está errado, pare e explique.

## Convenções

- Nomes de domínio em português sem acento (`Evento`, `falhaHeartbeat`); textos da tela em português com acento
- Testes do motor sem subir o Quarkus; testes da API com `@QuarkusTest`
- Commits pequenos, em português, um por tarefa do sprint
- Antes de usar uma API de biblioteca de que não tenha certeza, consulte a documentação da versão fixada

## Como trabalhar

Um sprint por vez, com `/sprint N`. Não adiante tarefas de outros sprints. O andamento fica em `sprints/PROGRESSO.md`.
