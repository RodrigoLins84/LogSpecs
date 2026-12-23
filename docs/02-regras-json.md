# 2. Formato das regras (JSON)

Schema: `contracts/regras.schema.json`. Exemplo completo: `examples/orangepi.regras.json`.

```json
{
  "versao": "1.0",
  "nome": "orangepipcplus",
  "cabecalhosInternos": [],
  "agrupamentos": [],
  "regras": [],
  "heartbeats": [],
  "rajadas": []
}
```

## Padrão: a lista de elementos

Um `padrao` é uma lista de elementos, lidos na ordem. Eles viram uma expressão regular RE2.

| Elemento | JSON | Significado |
|---|---|---|
| Texto fixo | `{"tipo":"fixo","texto":"lendo "}` | Texto igual ao escrito. Cada sequência de espaços casa com um ou mais espaços |
| Variável | `{"tipo":"variavel","nome":"pino","formato":"inteiro"}` | Captura um valor |
| Um de | `{"tipo":"um_de","valores":["a","b"],"nome":"x"}` | Uma das opções. `nome` é opcional. A opção mais longa é testada primeiro |
| Espaço | `{"tipo":"espaco"}` | Um ou mais espaços ou tabulações |
| Opcional | `{"tipo":"opcional","itens":[...]}` | Trecho que pode faltar |

### Formatos de variável

| Formato | Expressão |
|---|---|
| `inteiro` | `-?\d+` |
| `decimal` | `-?\d+(?:\.\d+)?` |
| `palavra` | `[^\s\[\]]+` (sem espaços nem colchetes) |
| `texto` | `.*?` (o menor trecho possível; pode ser vazio) |
| `ip` | `(?:\d{1,3}(?:\.\d{1,3}){3}\|[0-9A-Fa-f:]*:[0-9A-Fa-f:]+)` (só a forma; na tabela, `\|` é uma barra vertical simples) |
| `caminho` | `\S+` |
| `duracao` | `\d+(?:\.\d+)?\s?(?:ms\|us\|s\|min\|m\|h)` |
| `hexadecimal` | `(?:0x)?[0-9A-Fa-f]+` |
| `classe_java` | `(?:[A-Za-z_$][\w$]*\.)+[A-Z][\w$]*` |
| `data_hora` | Montada pela `mascara`: `yyyy MMM MM dd HH mm ss SSS SSSSSS`; o resto é literal |

A `mascara` é obrigatória em `data_hora`, não pode ser vazia e não é aceita nos outros formatos. Nela, `dd` aceita o dia com zero ou com espaço à esquerda (`07` ou ` 7`), como no syslog.

Os campos são guardados como **texto**. A conversão para número acontece só em ordenação e estatística.

### Campo `casar`

| Valor | Expressão final |
|---|---|
| `tudo` (padrão) | `^\s*(?:P)\s*$` |
| `inicio` | `^(?:P)` |
| `contem` | `(?:P)` |

## Cabeçalhos internos

Descrevem um segundo cabeçalho no começo do corpo. São testados na ordem, com `casar: inicio`, e só para os `processos` listados. O que sobra depois do trecho reconhecido é a **mensagem**.

`campoNivel` e `niveis` convertem o nível escrito no log em severidade: `ERROR` vira `ERRO`. Um nível fora da tabela não define severidade.

## Agrupamentos

Juntam várias linhas em um evento.

| Modo | Uso | Como funciona |
|---|---|---|
| `continuacao` | Stack trace Java | Uma linha **sem cabeçalho interno**, cujo corpo casa com um trecho de `continuacao`, junta-se ao evento anterior da mesma origem |
| `inicio_fim` | Oops e panic do kernel | Abre quando a mensagem casa com `inicio`, recebe todas as linhas da mesma origem e fecha em `fim` (que faz parte do grupo) |

- **Origem** é o trio host, processo e PID. Assim, uma linha do CRON no meio do stack trace não o quebra.
- O grupo também fecha ao chegar a `maxLinhas` ou se a próxima linha estiver a mais de `intervaloMaxSegundos` da última, para a frente ou para trás (ajuste de relógio).
- Passado o `maxLinhas`, o excedente de `continuacao` forma um novo grupo. No `inicio_fim`, só outro `inicio` abre um grupo, então as linhas seguintes viram eventos avulsos.
- As linhas sem cabeçalho do syslog acompanham a linha anterior: contam em `maxLinhas`, mas não capturam campos nem formam um grupo sozinhas. Elas nunca são separadas da linha anterior, então um grupo pode passar um pouco do limite.
- Variáveis capturadas nos trechos de `continuacao` viram campos do evento. Se repetirem, vale a última: em `Caused by:`, é a causa raiz. Se o padrão da regra tiver uma variável com o mesmo nome, vale a da regra.

## Regras

```json
{
  "id": "gpio_leitura",
  "nome": "Leitura de GPIO",
  "categoria": "METRICA",
  "severidade": "DO_NIVEL",
  "prioridade": "alta",
  "quando": { "cabecalhoInterno": "jboss" },
  "padrao": [
    { "tipo": "fixo", "texto": "lendo " },
    { "tipo": "variavel", "nome": "valor", "formato": "inteiro" },
    { "tipo": "fixo", "texto": " para pino " },
    { "tipo": "variavel", "nome": "pino", "formato": "inteiro" }
  ],
  "relatorio": { "acao": "distribuicao", "campo": "valor" }
}
```

- `quando`: todas as condições informadas precisam valer (`processos`, `cabecalhoInterno`, `agrupamento`).
- O padrão é testado na **mensagem** (sem os cabeçalhos). Em grupos, na mensagem da primeira linha.
- Ordem: prioridade `alta`, `normal`, `baixa`; na mesma prioridade, a ordem da lista. **A primeira que casar vence.**
- `severidade: DO_NIVEL` usa o nível do cabeçalho interno; sem nível, `INFO`.
- `relatorio.acao`: `contar` (padrão), `listar` (usa `frase`), `distribuicao` (usa `campo`) ou `ignorar` (só entra no total).

Não existe classificação por palavras soltas. Assim, "Regras do fail Over atualizadas" não vira erro por conter "fail".

## Heartbeats

```json
{
  "id": "hb_gpio",
  "nome": "Leitura do GPIO",
  "regra": "gpio_leitura",
  "chave": ["pino"],
  "intervaloSegundos": 11,
  "toleranciaSegundos": 5,
  "severidade": "ERRO"
}
```

Vigia a repetição dos eventos de uma regra. `chave` separa séries independentes: cada pino tem a sua. Regras de detecção em `03-motor.md`.

## Rajadas

Eventos **reconhecidos por alguma regra**, com severidade igual ou maior que `severidadeMinima`, mesmo host, mesma regra e mesmos campos, repetidos ao menos `minimo` vezes em `janelaSegundos`.

## Validação

Em três etapas: leitura do JSON, schema e validações extras. Cada uma só roda se a anterior não achou erros, e devolve todos os problemas que encontrar.

Cada erro traz `caminho` (ex.: `regras[2].padrao[1].nome`), `codigo` e `mensagem` em português.

| Código | Situação |
|---|---|
| `JSON_INVALIDO` | JSON malformado, vazio, com campo repetido, com mais de 100 níveis de aninhamento ou com valor que não pode ser lido |
| `SCHEMA` | Fora do formato de `contracts/regras.schema.json` |
| `ID_REPETIDO` | Dois itens da mesma lista com o mesmo `id` |
| `VARIAVEL_REPETIDA` | Nome usado duas vezes no mesmo padrão |
| `REFERENCIA_INEXISTENTE` | `quando`, `heartbeat.regra`, `heartbeat.chave`, `relatorio.campo`, `campoNivel` ou `{variavel}` da `frase` aponta para algo que não existe |
| `PADRAO_SEM_ANCORA` | `casar: contem` sem nenhum texto fixo nem `um_de`, em regras e em trechos de agrupamentos. Não contam os que estão dentro de `opcional` nem os textos só de espaços |
| `HEARTBEAT_REGRA_INATIVA` | Heartbeat usa regra com `ativa: false` |
| `REGRA_ENCOBERTA` (aviso) | Regra depois de outra só com `texto`, com condições iguais ou mais amplas. Vale a ordem em que são testadas, sem as inativas |

Para `campo`, `chave` e `frase`, contam as variáveis do padrão da regra e, se `quando.agrupamento` existir, as dos trechos de `continuacao`. Avisos não impedem salvar.
