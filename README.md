# logspec

Analisador de syslog do Linux com regras montadas em blocos (Blockly) e apoio de um modelo local no LM Studio.

O código é escrito pelo Claude Code, um sprint por vez. O andamento está em `sprints/PROGRESSO.md`.

## O que faz

- Lê arquivos syslog (até 200 MB cada, também em `.gz`), junta as linhas de um mesmo stack trace ou falha do kernel e classifica cada mensagem pelas regras.
- Aponta heartbeats interrompidos, rajadas de erros e mensagens que nenhuma regra reconheceu.
- Tem um editor de regras em blocos, com teste ao vivo nas linhas do log e histórico de versões.
- Com o LM Studio, que é opcional, explica mensagens, sugere regras e escreve o relatório da análise.

É para uso local, por uma pessoa: não tem login e, por padrão, escuta só em `127.0.0.1`.

## Como rodar

Precisa de JDK 21 e dos programas do servidor PostgreSQL 16 ou mais novo (`initdb`, `pg_ctl`, `psql`). Não usa contêineres.

```bash
./banco-local.sh iniciar     # banco do projeto em 127.0.0.1:5433, dados em dados/postgres
./mvnw quarkus:dev           # desenvolvimento, em http://localhost:8080
```

Para usar o aplicativo empacotado, com a interface dentro:

```bash
./mvnw package
java -jar target/quarkus-app/quarkus-run.jar
```

Rode sempre a partir desta pasta: os logs enviados ficam em `dados/arquivos`. As mudanças no banco são aplicadas sozinhas ao iniciar. Para usar outro banco, defina `LOGSPEC_DB_URL`, `LOGSPEC_DB_USUARIO` e `LOGSPEC_DB_SENHA`.

Para analisar pela linha de comando, sem banco:

```
java -jar target/quarkus-app/quarkus-run.jar analisar --regras REGRAS.json --data AAAA-MM-DD ARQUIVO...
```

## Primeiros passos

1. Em **Análises**, clique em **Nova análise** e envie um log. Para experimentar, use `examples/syslog-orangepi.log`: as regras de exemplo já vêm cadastradas.
2. No resultado, comece pelo **Resumo**, que mostra primeiro o que exige atenção.
3. Em **Regras**, ajuste ou crie regras e salve. Depois, no resultado, use **Reprocessar** para comparar.

## Logs das máquinas

Cada máquina envia o log dela ao servidor, com um programa próprio. As linhas ficam no banco e passam pelas regras do tipo do log.

1. Em **Regras**, use **Novo conjunto** se o tipo de log precisar de regras próprias.
2. Em **Tipos de log**, crie um tipo e escolha o conjunto.
3. Em **Cadastro de logs**, cadastre o log e copie a chave: ela só aparece uma vez. Máquinas com o mesmo nome são distinguidas pelo nome do log, como `syslog_atanasio` e `syslog_patioestacao`.
4. Na tela **Log**, a página inicial, escolha o log na barra da esquerda para ler qualquer período, em páginas de no máximo 24 horas. A cor, o ícone e o texto de cada linha dizem se ela já foi processada e se alguma regra a reconheceu.
5. Depois de mudar as regras, use **Reprocessar período** para aplicá-las a linhas antigas.

Para receber logs de outras máquinas, o aplicativo precisa escutar na rede:

```bash
QUARKUS_HTTP_HOST=0.0.0.0 java -jar target/quarkus-app/quarkus-run.jar
```

Outras máquinas só alcançam a recepção, em `/api/recepcao/`, que exige a chave. As telas e o resto respondem 403 a elas: use-os no servidor, em `http://localhost:8080`, e não pelo IP da VPN. Libere a porta 8080 no firewall só para a interface da VPN, e não ponha um proxy reverso na mesma máquina, porque todo acesso pareceria local. Por exemplo, com o `ufw` e uma VPN na interface `wg0`:

```bash
sudo ufw allow in on wg0 to any port 8080 proto tcp
```

### Instalar o enviador em uma máquina

É um jar só, que envia o que há de novo no log e termina. Precisa de Java 11 ou mais novo na máquina. No projeto, gere `enviador/target/enviador.jar` e copie-o para ela:

```bash
cd enviador && ../mvnw package
```

Na máquina, crie as pastas e um usuário que só lê os logs. No Debian e no Armbian, o grupo que pode lê-los é o `adm`:

```bash
sudo useradd --system --groups adm --shell /usr/sbin/nologin logspec
sudo install -d /opt/logspec /etc/logspec
sudo install -d -o logspec -m 700 /var/lib/logspec
sudo install -m 644 enviador.jar /opt/logspec/
```

Crie o arquivo de configuração, legível só por esse usuário, e cole nele o conteúdo que a tela **Cadastro de logs** mostrou junto com a chave:

```bash
sudo install -o logspec -m 600 /dev/null /etc/logspec/syslog_atanasio.properties
sudoedit /etc/logspec/syslog_atanasio.properties
```

No Armbian, `/var/log` costuma ficar na memória, e a rotação é feita em `/var/log.hdd`. Se essa pasta existir na máquina, acrescente à configuração, **antes do primeiro envio**:

```properties
rotacionados=/var/log.hdd
```

Teste à mão. O primeiro envio manda também os arquivos rotacionados (`syslog.1`, `syslog.2.gz`…) e pode demorar. Se for interrompido, rode de novo:

```bash
sudo -u logspec java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties
```

Depois, agende com `sudo crontab -u logspec -e`:

```
*/5 * * * * java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties > /dev/null
```

O cron procura programas em poucas pastas: se `command -v java` não mostrar `/usr/bin/java`, use o caminho completo. Para outro log da mesma máquina, repita com outro cadastro, outra configuração e outra linha no cron.

Para conferir a contagem, compare as linhas da máquina com as do banco, logo depois do primeiro envio:

```bash
sudo sh -c 'zcat -f /var/log/syslog /var/log/syslog.[0-9]* | wc -l'        # na máquina
psql -h 127.0.0.1 -p 5433 -U logspec logspec -c "select l.maquina, l.nome, count(*)
  from log_maquina l join linha_log on log_id = l.id group by l.id"         # no servidor; a senha é logspec
```

A máquina pode ter algumas a mais, que chegaram depois do envio. Quando o `logrotate` apagar os arquivos mais antigos, ela passa a ter menos.

## Cópia de segurança

```bash
./copia-de-seguranca.sh criar                # em dados/copias; aceita outra pasta
```

A cópia tem o banco e os arquivos enviados, e pode ser feita com o aplicativo no ar. Ela contém os logs inteiros e só o seu usuário pode lê-la: guarde-a em outro disco, com o mesmo cuidado.

Para restaurar, use um banco e uma pasta de arquivos novos. Os dados atuais não são apagados: ficam nas pastas renomeadas. Com o aplicativo parado:

```bash
./banco-local.sh parar
mv dados/postgres dados/postgres.antigo
mv dados/arquivos dados/arquivos.antigo
./banco-local.sh iniciar
./copia-de-seguranca.sh restaurar dados/copias/logspec-AAAAMMDD-HHMMSS.tar
```

Depois, inicie o aplicativo. Os enviadores das máquinas reenviam sozinhos o que chegou depois da cópia, se ainda estiver nos arquivos delas. Um servidor PostgreSQL mais antigo que o da cópia pode não aceitá-la.

## Assistente com o LM Studio

Abra o LM Studio, inicie o servidor local dele e, em **Configurações > Configurações do LLM**, teste a conexão e escolha o modelo. O endereço padrão é `http://localhost:1234/v1`.

| Botão | Onde | O que vai para o modelo |
|---|---|---|
| **Explicar** | Não reconhecidos e detalhe do evento | O processo e as linhas escolhidas |
| **Sugerir regra** | Não reconhecidos | As mensagens escolhidas. A regra abre no editor e só é gravada se você salvar |
| **Gerar relatório** | Resumo | Os números da análise e os campos extraídos pelas regras, sem as linhas do log. O texto fica gravado na análise |

As respostas podem conter erros. Sem o LM Studio, o resto do sistema funciona normalmente.

## Testes

```bash
./mvnw verify                # backend
(cd enviador && ../mvnw verify)   # enviador, contra o jar do servidor; antes, rode ./mvnw package

nvm use                      # Node 22, para os comandos npm
cd src/main/webui
npm ci                       # só na primeira vez
npm run lint
npm test
npx playwright install chromium-headless-shell   # só na primeira vez
npm run e2e                  # no navegador; antes, rode ./mvnw package na raiz
```

## Sincronizar com o GitHub

Crie um repositório vazio e **privado** no GitHub e um token *fine-grained* só para ele, com as permissões **Contents** e **Workflows** de leitura e escrita. Depois:

```
/sincronizar TOKEN USUARIO/REPOSITORIO   # no Claude Code, na primeira vez
/sincronizar TOKEN                       # depois
```

Assim o token fica gravado na conversa do Claude Code. Use um com validade curta, só para este repositório. Para ele não ficar em lugar nenhum, rode `./sincronizar-github.sh` no terminal, que o pergunta. Nenhuma das formas grava o token no projeto nem força o envio.

Antes de enviar, ele procura chaves, senhas e arquivos proibidos em todo o histórico da `main`. Os nomes que não podem sair, como o de um cliente, ficam em `.termos-sensiveis`, um por linha e fora do Git. Se achar algo, ele para e não envia nada. É uma rede de proteção, e não uma garantia: não reconhece um dado que ninguém listou.

## Desenvolvimento

O projeto avança um sprint por vez, no Claude Code, com `/sprint N`. As regras do projeto estão em `CLAUDE.md`, e as decisões, em `docs/08-decisoes.md`.

## O que há aqui

| Caminho | Conteúdo |
|---|---|
| `CLAUDE.md` | Regras do projeto, lidas pelo Claude Code em toda sessão |
| `docs/` | Especificação do sistema |
| `sprints/` | Tarefas e critérios de aceite de cada sprint |
| `enviador/` | Programa que envia os logs das outras máquinas |
| `contracts/` | Formatos que o código precisa respeitar (JSON Schema e SQL) |
| `examples/` | Regras e logs de exemplo, com o resultado esperado |
