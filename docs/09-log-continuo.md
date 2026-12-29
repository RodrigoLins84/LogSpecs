# 9. Log contínuo por máquina

**Situação:** cadastro de tipos e logs pronto (sprint 12); o resto é proposta, para os sprints 13 a 16. As decisões abaixo (P1 a P12) entram em `08-decisoes.md`, com número definitivo, no sprint que as implementar. Já entraram P3 (D69), P4 (D70) e a chave de P8 (D71).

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

## Recomeçar do ponto certo

**Só a data da última linha não basta.** O syslog tradicional marca o horário até o segundo. Em um syslog real de 14.261 linhas, 4.329 (30%) dividem o segundo com outra, e um único segundo chega a ter 25. Recomeçar "depois da data" perderia linhas; recomeçar "a partir da data" as repetiria.

Por isso o marcador tem três partes:

- `dataUltimaLinha`: a data completa da última linha salva. Define o ano das próximas e é o plano B para achar o ponto de retomada;
- `posicao`: o byte seguinte à última linha enviada, contado no conteúdo descompactado;
- `arquivo`: SHA-256 da primeira linha, que identifica o arquivo mesmo depois de renomeado.

**Nem perda nem repetição.** O servidor guarda o marcador na mesma transação das linhas. Cada página traz o `marcadorAnterior` e o novo. Se o anterior não for o que o servidor tem, a resposta é 409 com o marcador certo, e o enviador continua dali. Isso cobre a resposta perdida, o arquivo de estado apagado e o banco restaurado de uma cópia antiga.

**Rotação (`logrotate`).** Se o arquivo atual não é mais o do marcador, o enviador procura o antigo ao lado (`syslog.1`, `syslog-20261229`, `syslog.2.gz`), termina de enviá-lo, segue pelos mais novos em ordem e só então começa o atual. Se não o achar, usa `dataUltimaLinha`: pula o que for anterior e avisa que pode haver um buraco.

**Primeiro envio.** Sem marcador no servidor nem estado local, o enviador manda todo o histórico que ainda existe na máquina: todos os arquivos rotacionados, também em `.gz`, do mais antigo para o mais novo, e por fim o atual.

- A ordem vem do número ou da data no nome (`syslog.4.gz`, `syslog.3.gz`… `syslog.1`, `syslog`), e não da data de modificação, que uma cópia pode mudar.
- Dois arquivos com a mesma primeira linha são o mesmo log, com e sem compressão: só um é enviado.
- Um `.gz` corrompido é enviado até onde der para ler, com aviso, e o envio segue no próximo.
- Pode levar várias execuções. Se for interrompido, recomeça do marcador, como qualquer envio.

## Ano das linhas

O ano é decidido na recepção e gravado. Não muda depois.

- O pedido leva `dataReferencia`: a data da última linha salva. No primeiro envio, quando ela não existe, é a data da primeira linha do arquivo mais antigo. O enviador a obtém lendo todos os arquivos uma vez, na ordem do envio, e contando as viradas de ano para trás a partir da data atual da máquina. Assim, um histórico de mais de um ano também recebe os anos certos.
- Uma queda de mais de 6 meses em relação à linha anterior é virada de ano; uma subida de mais de 6 meses é volta ao ano anterior (D15).
- Linhas em formato ISO já trazem o ano.
- Linha sem cabeçalho recebe o horário da anterior.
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
| 400 | Mais de 1.000 linhas, nenhuma linha ou campo inválido |
| 401 | Chave ausente, errada ou revogada |
| 409 | `marcadorAnterior` diferente do gravado. Traz o `marcador` atual |
| 413 | Página com mais de 8 MB ou linha com mais de 1 MB (D37) |

`GET /api/recepcao/marcador` devolve o marcador atual, para o enviador que perdeu o estado.

## Enviador

Aplicativo Java separado, em `enviador/`, com `pom.xml` próprio: um único jar, sem Quarkus nem banco.

Envia o que falta e termina. O mesmo comando serve no cron e na linha de comando, e cada log tem o próprio arquivo de configuração:

```
java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties
*/5 * * * * java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties
```

```properties
# endereço do servidor na VPN
servidor=http://10.8.0.1:8080
chave=...
arquivo=/var/log/syslog
estado=/var/lib/logspec/syslog_atanasio.estado
```

1. Pega uma trava. Se outra execução ainda estiver rodando, sai com sucesso.
2. Lê o estado; sem ele, pergunta o marcador ao servidor.
3. Envia página a página. Depois de cada 200, grava o estado em um arquivo temporário e o renomeia, para uma queda de energia não o deixar pela metade.
4. Para no fim do arquivo. Uma última linha ainda sem `\n` fica para a próxima execução.

Sem conexão ou com erro 5xx, tenta mais 3 vezes, com espera crescente, e sai com código 1: o próximo cron recomeça do estado. Uma página também fecha antes das 1.000 linhas se chegar a 4 MB. O usuário do cron precisa poder ler o log (no Debian e no Armbian, grupo `adm`), e o arquivo com a chave deve ter permissão `600`.

## Processamento

- Em segundo plano, um log por vez, acordado a cada página. Vale a versão mais nova do conjunto de regras do tipo.
- O motor lê as linhas `NAO_PROCESSADA` na ordem de chegada. Só os eventos **fechados** são gravados, na mesma transação que muda a situação das linhas deles.
- Um grupo aberto no fim da página continua `NAO_PROCESSADA` e é relido na próxima vez. Assim um stack trace dividido entre duas páginas vira um evento só, e não há estado em memória a perder em um reinício.
- Se passar 10 minutos sem páginas novas, os grupos abertos são fechados com `fim_do_log`. Sem isso, a falha do kernel que derrubou a máquina nunca apareceria. O prazo usa o relógio do servidor, mas não entra em nenhum horário de evento (regra 7).
- **Reprocessar período:** apaga os eventos do período e devolve as linhas a `NAO_PROCESSADA`, para aplicar regras novas a linhas antigas. O período é alargado até caberem eventos inteiros. Salvar regras não reprocessa nada sozinho.

O resultado não pode depender do tamanho das páginas. Esse é o teste principal do sprint 15.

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
  -- mais as colunas de "evento" que descrevem o resultado:
  -- ocorrido_em, host, processo, pid, regra, categoria, severidade, campos, mensagem...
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
| **Logs** (painel) | Os logs disponíveis: nome, máquina, tipo, período guardado, último recebimento e quantas linhas em cada situação |
| **Log** | Linhas na ordem do log, com data inicial e final, filtro por situação e texto, legenda com a contagem no período e a cor em cada linha. Clicar abre o evento, com as linhas do grupo e os campos |
| **Tipos de log** | Cadastro, com a escolha do conjunto de regras |
| **Cadastro de logs** | Nome, máquina, caminho do arquivo e tipo. Mostra a chave uma única vez, com o arquivo de configuração e o comando prontos para copiar. Permite trocar a chave: a antiga deixa de valer na hora |

## Segurança

O aplicativo não tem login e escuta só em `127.0.0.1` (D9). Para receber da rede, é preciso abri-lo, e isso não pode expor o resto:

- com `quarkus.http.host` aberto, um filtro só deixa passar `/api/recepcao/` para quem não é a própria máquina. O resto responde 403;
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
- Explicar e Sugerir regra a partir do painel. Hoje dependem de uma análise.
- Apagar linhas antigas automaticamente. O log cresce sem limite; o sprint 16 mede quanto ocupa, para decidir o prazo.
- Alertas.
