# 9. Log contínuo por máquina

**Situação:** cadastro de tipos e logs (sprint 12), recepção (sprint 13), enviador (sprint 14) e processamento (sprint 15) e painel (sprint 16) prontos. As decisões abaixo (P1 a P12) estão em `08-decisoes.md`, com número definitivo: P1 e P2 (D75), P3 (D69), P4 (D70), P5 a P7 (D88 a D90), P8 (D71 e D76) e P9 a P12 (D80 a D83).

## O que muda

Hoje o usuário envia um arquivo e recebe uma análise fechada. Agora cada máquina também terá um log que cresce sozinho no banco:

```
Máquina remota                               Servidor logspec
/var/log/syslog ── enviador ─────────► POST /api/recepcao/paginas
                   até 1000 linhas              │ grava as linhas: NAO_PROCESSADA
                   guarda onde parou            ▼
                                         processamento em segundo plano
                                         regras do tipo do log
                                                │ PROCESSADA ou SEM_REGRA
                                                ▼
                                         painel: log, período e legenda
```

A análise de arquivos avulsos continua igual, com as próprias tabelas.

## Conceitos

| Nome | O que é |
|---|---|
| **Tipo de log** | Nome, descrição e o conjunto de regras que processa os logs desse tipo |
| **Log** | Um arquivo de uma máquina: nome do log, nome da máquina, caminho do arquivo, tipo e a chave de envio |
| **Página** | De 1 a 1.000 linhas seguidas, gravadas em uma transação |
| **Marcador** | Até onde o envio chegou: arquivo, posição nele e data da última linha, já com o ano |

**Máquinas com o mesmo nome.** Duas máquinas podem se chamar `orangepi` e as duas enviarem `/var/log/syslog`. O nome do log as distingue, como `syslog_atanasio` e `syslog_patioestacao`. Só não pode repetir a máquina **e** o nome do log. O servidor reconhece o log pela chave, e nunca pelo nome da máquina que aparece nas linhas.

## Situação da linha

| Situação | Legenda | Cor | Significado |
|---|---|---|---|
| `NAO_PROCESSADA` | Não processada | cinza | Recebida, à espera das regras ou de um grupo que ainda pode crescer |
| `PROCESSADA` | Processada | verde | Faz parte de um evento que uma regra reconheceu |
| `SEM_REGRA` | Processada, sem regra compatível | laranja | Passou pelas regras e nenhuma casou |

A legenda tem sempre cor, ícone e texto, para não depender só da cor. A severidade do evento é outra informação, em outra coluna.

Toda linha que saiu de `NAO_PROCESSADA` aponta para o evento dela. As `SEM_REGRA` apontam para um evento `NAO_RECONHECIDO`. Uma linha em branco, ou sem cabeçalho e recebida depois de o evento anterior ser fechado, fica com o evento e a situação da linha anterior (D92). A única exceção são as linhas em branco ou sem cabeçalho no começo do log, antes de qualquer evento: ficam `SEM_REGRA` e sem evento.

## Recomeçar do ponto certo

**Só a data da última linha não basta.** O syslog tradicional marca o horário até o segundo. Em um syslog real de 14.261 linhas, 4.329 (30%) dividem o segundo com outra, e um único segundo chega a ter 25. Recomeçar "depois da data" perderia linhas; recomeçar "a partir da data" as repetiria.

Por isso o marcador tem três partes:

- `dataUltimaLinha`: a data completa da última linha salva. Define o ano das próximas e é o plano B para achar o ponto de retomada;
- `posicao`: o byte seguinte à última linha enviada, contado no conteúdo descompactado;
- `arquivo`: SHA-256 da primeira linha, que identifica o arquivo mesmo depois de renomeado.

**Nem perda nem repetição.** O servidor guarda o marcador na mesma transação das linhas. Cada página traz o `marcadorAnterior` e o novo. Se o anterior não for o que o servidor tem, a resposta é 409 com o marcador certo, e o enviador continua dali. Isso cobre a resposta perdida, o arquivo de estado apagado e o banco restaurado de uma cópia antiga.

**Rotação (`logrotate`).** Se o arquivo atual não é mais o do marcador, o enviador procura o antigo ao lado (`syslog.1`, `syslog-20261229`, `syslog.2.gz`), termina de enviá-lo, segue pelos mais novos em ordem e só então começa o atual. Se não o achar, usa `dataUltimaLinha`: recomeça na primeira linha com essa data ou posterior e avisa que pode haver um buraco (D85).

O antigo só é dado como terminado quando um mais novo já tem uma linha completa (D84): logo depois da rotação, o programa que grava o log ainda escreve nele. Pelo mesmo motivo, só então vai uma última linha sem `\n`.

**Primeiro envio.** Sem marcador no servidor nem estado local, o enviador manda todo o histórico que ainda existe na máquina: todos os arquivos rotacionados, também em `.gz`, do mais antigo para o mais novo, e por fim o atual.

- A ordem vem do número ou da data no nome (`syslog.4.gz`, `syslog.3.gz`… `syslog.1`, `syslog`), e não da data de modificação, que uma cópia pode mudar.
- Dois arquivos com a mesma primeira linha são o mesmo log, com e sem compressão: só um é enviado, de preferência o sem compressão. Se os tamanhos não baterem, há um aviso.
- Outros formatos, como `.xz`, ficam de fora, com aviso.
- Um `.gz` corrompido é enviado até onde der para ler, com aviso, e o envio segue no próximo.
- Pode levar várias execuções. Se for interrompido, recomeça do marcador, como qualquer envio.

## Ano das linhas

O ano é decidido na recepção e gravado. Não muda depois.

- Cada linha é datada a partir da anterior. Para a primeira de uma página, vale a `dataUltimaLinha` do marcador gravado.
- No primeiro envio, quando não há marcador, o pedido leva `dataReferencia`: a data da primeira linha do arquivo mais antigo. O enviador a obtém lendo todos os arquivos uma vez, na ordem do envio, e contando as viradas de ano para trás a partir da data atual da máquina. Assim, um histórico de mais de um ano também recebe os anos certos.
- Uma queda de mais de 6 meses em relação à linha anterior é virada de ano; uma subida de mais de 6 meses é volta ao ano anterior (D15).
- Linhas em formato ISO já trazem o ano, que vale também para a linha seguinte.
- Linha sem cabeçalho, em branco ou com uma data que não existe naquele ano recebe o horário da anterior.
- Limite conhecido: um log com mais de 6 meses de silêncio é datado errado, como hoje.

A resposta devolve a `dataUltimaLinha` com o ano, e é ela que o enviador guarda.

## Recepção

`POST /api/recepcao/paginas`, com `Authorization: Bearer <chave do log>`. A chave já diz qual é o log.

```json
{
  "marcadorAnterior": {"arquivo": "9f2c…", "posicao": 81234, "dataUltimaLinha": "2026-12-29T10:15:02"},
  "dataReferencia": "2026-12-29T10:15:02",
  "arquivo": "9f2c…",
  "posicao": 164020,
  "linhas": ["Dec 29 10:15:02 orangepipcplus CRON[4720]: (root) CMD (/root/redeploy.sh)"]
}
```

| Resposta | Quando |
|---|---|
| 200 | Gravada. Traz o novo `marcador` |
| 400 | Mais de 1.000 linhas, nenhuma linha, linha com `\n` no meio ou campo inválido |
| 401 | Chave ausente, errada ou revogada |
| 409 | `marcadorAnterior` diferente do gravado. Traz o `marcador` atual, que falta se o servidor ainda não tiver nada |
| 413 | Página com mais de 8 MB ou linha com mais de 1 MB (D37) |

Com erro, nada é gravado.

- `dataReferencia` é obrigatória só no primeiro envio. Depois pode faltar; se vier, tem de ser igual à `dataUltimaLinha` do marcador.
- `arquivo` é o SHA-256 em hexadecimal, com 64 letras minúsculas e números. No mesmo arquivo, `posicao` tem de crescer.
- O limite de 1 MB por linha é em bytes UTF-8, e o de 8 MB é do JSON inteiro. Um byte zerado ocupa 6 no JSON (`\u0000`).
- As linhas em branco também são gravadas, para a contagem bater com a do arquivo.
- O texto fica como veio, com cores e `#033`. Só sai o `\r` do fim, e vira `�` o que o PostgreSQL não aceita: o caractere nulo e metade de um par UTF-16.

`GET /api/recepcao/marcador` devolve `{"marcador": …}`, para o enviador que perdeu o estado, ou `{}` se o log ainda não recebeu nada.

## Enviador

Aplicativo Java separado, em `enviador/`, com `pom.xml` próprio: um único jar, sem Quarkus nem banco.

Envia o que falta e termina. O mesmo comando serve no cron e na linha de comando, e cada log tem o próprio arquivo de configuração:

```
java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties
*/5 * * * * java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties > /dev/null
```

```properties
# endereço do servidor na VPN
servidor=http://10.8.0.1:8080
chave=...
arquivo=/var/log/syslog
estado=/var/lib/logspec/syslog_atanasio.estado
# opcional: outra pasta com os arquivos rotacionados, como no Armbian (D87)
rotacionados=/var/log.hdd
```

1. Pega uma trava. Se outra execução ainda estiver rodando, sai com sucesso.
2. Lê o estado; sem ele, pergunta o marcador ao servidor.
3. Envia página a página. Depois de cada 200, grava o estado em um arquivo temporário e o renomeia, para uma queda de energia não o deixar pela metade.
4. Para no fim do arquivo. Uma última linha ainda sem `\n` fica para a próxima execução.

Sem conexão ou com erro 5xx, tenta mais 3 vezes, depois de 2, 8 e 32 segundos, e sai com código 1: o próximo cron recomeça do estado. Uma página também fecha antes das 1.000 linhas se o JSON chegar a 4 MB. Uma linha com mais de 1 MB, que o servidor recusaria, vai dividida em pedaços, com aviso (D83). O usuário do cron precisa poder ler o log (no Debian e no Armbian, grupo `adm`), e o arquivo com a chave deve ter permissão `600`.

O resumo sai na saída padrão, e avisos e erros, na de erro. O arquivo de configuração é lido como UTF-8, e um campo desconhecido é erro. A trava é o arquivo `<estado>.trava`, que não deve ser apagado.

## Processamento

- Em segundo plano, um log por vez, acordado a cada página. Vale a versão mais nova do conjunto de regras do tipo.
- O motor lê as linhas na ordem de chegada, a partir da primeira `NAO_PROCESSADA`. Só os eventos **fechados** são gravados, na mesma transação que muda a situação das linhas deles.
- Um grupo aberto no fim da página continua `NAO_PROCESSADA` e é relido na próxima vez. Assim um stack trace dividido entre duas páginas vira um evento só, e não há estado em memória a perder em um reinício. Ao iniciar, o aplicativo continua os logs que têm linhas pendentes.
- Na releitura, as linhas já processadas que vêm depois da primeira pendente também passam pelo motor, mas só para marcar o tempo: não abrem nem aumentam eventos (D91). Sem elas, um grupo que venceu por causa do horário de uma dessas linhas poderia juntar mais linhas, e o resultado dependeria das páginas.
- A última linha recebida sempre espera a seguinte, que pode ser uma continuação sem cabeçalho.
- Se as regras forem recusadas ou o banco falhar, as linhas continuam `NAO_PROCESSADA`, o erro vai para o log do aplicativo e há nova tentativa a cada minuto. Os outros logs não são afetados.
- Se passar 10 minutos sem páginas novas, os grupos abertos são fechados com `fim_do_log`. Sem isso, a falha do kernel que derrubou a máquina nunca apareceria. O prazo usa o relógio do servidor, mas não entra em nenhum horário de evento (regra 7). A verificação é feita a cada minuto. Os dois tempos mudam em `logspec.continuo.fechar-depois-de` e `logspec.continuo.verificar-a-cada`.
- **Reprocessar período:** apaga os eventos do período e devolve as linhas a `NAO_PROCESSADA`, para aplicar regras novas a linhas antigas. O período é alargado até caberem eventos inteiros. Salvar regras não reprocessa nada sozinho.
  - `POST /api/logs/{id}/reprocessamento`, com `{"de": "2026-12-29T10:00:00", "ate": "2026-12-29T11:00:00"}`. Os dois extremos entram. A resposta, 202, traz o período alargado e quantas linhas voltaram para a fila.
  - Entram todas as linhas que chegaram entre a primeira e a última do período. Se o relógio da máquina voltou, isso inclui linhas de outros horários.
  - Um grupo não passa do fim do período alargado, mesmo que uma regra nova permitisse juntar as linhas seguintes. Nesse caso, reprocesse um período maior.

O resultado não pode depender do tamanho das páginas. Esse é o teste principal, com o exemplo e com logs sorteados (`AnalisadorContinuoTest` e `ProcessadorTest`). A exceção é o fechamento por 10 minutos sem páginas: se o resto do grupo chegar depois, vira outro evento, até o período ser reprocessado.

## Banco

```sql
create table tipo_log (
  id uuid primary key,
  nome text not null unique,
  descricao text,
  conjunto_id uuid not null references conjunto_regras(id),
  criado_em timestamptz not null default now()
);

create table log_maquina (
  id uuid primary key,
  maquina text not null,
  nome text not null,
  caminho text not null,           -- do arquivo na máquina, só para montar a configuração
  tipo_id uuid not null references tipo_log(id),
  chave_sha256 text not null unique,
  marcador jsonb,
  ultimo_recebimento timestamptz,
  criado_em timestamptz not null default now(),
  unique (maquina, nome)
);

create table evento_continuo (
  id bigint generated always as identity primary key,
  log_id uuid not null references log_maquina(id) on delete cascade,
  versao_regras_id uuid not null references versao_regras(id),
  -- mais as colunas de "evento" que descrevem o resultado: ocorrido_em, host, processo, pid, cabecalho_interno,
  -- agrupamento, regra, categoria, severidade, repeticoes, campos e mensagem.
  -- As linhas e o texto estão em linha_log, pelo evento_id.
);

create table linha_log (
  log_id uuid not null references log_maquina(id) on delete cascade,
  numero bigint not null,          -- ordem de chegada; nunca volta
  horario timestamp not null,      -- local da máquina, já com o ano
  texto text not null,             -- linha original, com cabeçalho; caractere nulo vira �
  situacao text not null check (situacao in ('NAO_PROCESSADA','PROCESSADA','SEM_REGRA')),
  evento_id bigint references evento_continuo(id) on delete set null,
  primary key (log_id, numero)
);
create index linha_periodo on linha_log (log_id, horario, numero);
create index linha_pendente on linha_log (log_id, numero) where situacao = 'NAO_PROCESSADA';
create index linha_evento on linha_log (evento_id);
```

Se a primeira linha de um log não tiver cabeçalho nem anterior, recebe o horário de `dataReferencia`.

## Telas

| Tela | Conteúdo |
|---|---|
| **Sumário dos logs** | Os logs disponíveis: nome, máquina, tipo, período guardado, último recebimento e quantas linhas em cada situação |
| **Log** | Linhas na ordem de chegada, em páginas de no máximo 24 horas (D95), com data inicial e final, filtro por situação, severidade e texto, legenda com a contagem no período e a cor em cada linha. Clicar abre o evento, com as linhas do grupo e os campos |
| **Linhas sem regra** | As mensagens do período que nenhuma regra reconheceu, agrupadas, para explicar e sugerir regras com o LM Studio (`05-assistente-lm-studio.md`) |
| **Tipos de log** | Cadastro, com a escolha do conjunto de regras |
| **Cadastro de logs** | Nome, máquina, caminho do arquivo e tipo. Mostra a chave uma única vez, com o arquivo de configuração e o comando prontos para copiar. Permite trocar a chave: a antiga deixa de valer na hora |

**Do log à regra:** na tela Log, a legenda leva a Linhas sem regra, com o mesmo período. A regra sugerida abre no editor, sem salvar. Depois de salva, vale para as linhas novas; para as antigas, reprocesse o período pelo link que aparece. Uma linha `SEM_REGRA` sem evento, no começo do log, não entra na lista.

## Espaço em disco

Medido em 29/12/2026, com o jar, as regras de exemplo e um syslog real de 14.261 linhas por dia, repetido por 351 dias: 5.005.611 linhas em um log, sem nenhum reprocessamento.

| Por milhão de linhas | Tabela | Índices | Total |
|---|---|---|---|
| `linha_log` | 270 MB | 230 MB | 500 MB |
| `evento_continuo` | 220 MB | 70 MB | 290 MB |
| **Soma** | 490 MB | 300 MB | **cerca de 800 MB** |

Quase toda linha desse log vira um evento. Um log com muitos stack traces ocupa menos em `evento_continuo`. Reprocessar deixa espaço vazio, que o PostgreSQL reaproveita mas não devolve ao disco.

Uma máquina assim gera cerca de 11 MB por dia: 340 MB por mês ou **4 GB por ano**. O tempo de abrir um dia não depende do tamanho do log: 0,03 s com 5 milhões de linhas. Só a tela Logs, que conta tudo, cresce com ele: 0,3 s para essas linhas.

**Prazo de guarda proposto: 12 meses**, à espera da decisão do usuário. São cerca de 4 GB por máquina, e permitem comparar com a mesma época do ano anterior. Nada é apagado hoje. Quando for implementado, a exclusão deve ser por período inteiro, com os eventos juntos, e sem apagar linhas não processadas.

## Cópia de segurança

`./copia-de-seguranca.sh criar` junta o banco e os arquivos enviados em um arquivo só, com o aplicativo no ar ou parado. `restaurar` só aceita um banco e uma pasta de arquivos vazios. Os passos estão no `README.md`.

Depois de restaurar, o servidor tem um marcador mais antigo que o estado do enviador. O primeiro envio recebe 409 com o marcador certo e reenvia o que falta, desde que as linhas ainda existam na máquina: o que a rotação já tiver apagado lá se perde. Por isso, faça cópias em intervalos menores que o tempo que a máquina guarda os arquivos rotacionados.

## Segurança

O aplicativo não tem login e escuta só em `127.0.0.1` (D9). Para receber da rede, é preciso abri-lo, e isso não pode expor o resto:

- para receber, inicie com `QUARKUS_HTTP_HOST=0.0.0.0`. O padrão continua `127.0.0.1`. Não use o IP da VPN: o `localhost` deixaria de responder, e com ele a interface;
- um filtro só deixa passar `/api/recepcao/` para quem não acessa por loopback (`127.0.0.1` ou `::1`). O resto, com a interface, responde 403, mesmo no próprio servidor se o endereço usado for o da VPN. Vale o endereço da conexão; `X-Forwarded-For` é ignorado;
- a chave vale para um log só, tem 256 bits aleatórios e fica no banco apenas como SHA-256;
- as máquinas chegam ao servidor por VPN, que já criptografa o caminho, então HTTP basta. O firewall do servidor deve aceitar a porta 8080 só pela interface da VPN. Sem a VPN, seria preciso HTTPS ou um túnel SSH;
- não ponha um proxy reverso na mesma máquina: todo acesso pareceria local e o filtro deixaria passar tudo.

O conteúdo das linhas continua não confiável (regra 6).

## Decisões propostas

| # | Decisão | Motivo |
|---|---|---|
| P1 | Marcador com arquivo, posição e data, e não só a data | 30% das linhas do log real dividem o segundo com outra |
| P2 | O servidor guarda o marcador junto com as linhas | É o que impede perda e repetição quando a resposta se perde |
| P3 | O tipo aponta para um conjunto de regras existente, e vale a versão mais nova | Aproveita o editor e o histórico. Cada evento guarda a versão usada |
| P4 | Tabelas próprias, sem mexer em `analise` e `evento` | As análises atuais não correm risco |
| P5 | Grupos abertos ficam pendentes no banco, e não em memória | Sobrevive a reinício e o resultado não depende das páginas |
| P6 | Grupo aberto há 10 minutos sem páginas é fechado | Uma máquina que travou não manda a linha seguinte |
| P7 | Regra nova só vale para linhas novas, até o usuário reprocessar | Reprocessar meses de log sem pedido seria lento e mudaria resultados já vistos |
| P8 | Chave por log e filtro por origem, em vez de login | O uso continua sendo de uma pessoa |
| P9 | Enviador em projeto separado, compilado com `release 11` | As máquinas usam Java 12, que roda esse jar. O 11 é o primeiro com o `HttpClient`, e o 12 já não recebe correções: assim o jar também serve se elas mudarem para outra versão |
| P10 | Jackson dentro do jar do enviador | Única dependência, a mesma do servidor. Escrever JSON à mão convida a erro com texto de log |
| P11 | O primeiro envio inclui todos os arquivos rotacionados | Escolha do usuário: guardar o máximo de histórico disponível |
| P12 | O enviador manda a linha inteira, sem interpretar | Regras e limpeza ficam só no servidor. Atualizá-las não exige mexer nas máquinas |

## Fora deste ciclo

- Falhas de heartbeat e rajadas no log contínuo. Exigem decidir o que é "início" e "fim" em um log que não acaba.
- Apagar linhas antigas automaticamente. O log cresce sem limite; veja "Espaço em disco".
- Alertas.
