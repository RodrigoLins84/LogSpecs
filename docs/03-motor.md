# 3. Motor

Java puro, em `motor/`. Entrada principal:

```java
ResultadoAnalise analisar(ConjuntoRegrasCompilado regras, List<FonteLinhas> arquivos, LocalDate dataReferencia, ConsumidorEventos saida)
```

Os eventos saem por `ConsumidorEventos`, em ordem, sem ficarem todos em memória. Compilar as regras é uma etapa separada, que devolve os erros de validação.

Para o log contínuo, há outra entrada, que recebe linhas já com o ano e pode parar em qualquer ponto:

```java
AnalisadorContinuo analisador = new AnalisadorContinuo(regras, saida);
analisador.receber(new LinhaDatada(numero, horario, texto, jaProcessada));
analisador.concluir(); // só quando nada mais puder se juntar às linhas recebidas
```

`SaidaContinua` recebe só os eventos fechados. Um grupo aberto não sai: na vez seguinte, um analisador novo relê o log a partir da primeira linha que não saiu, com as que já saíram marcadas. A leitura dos registros, o agrupamento e as regras são os mesmos; heartbeats e rajadas ficam de fora (`09-log-continuo.md`).

## Etapas

### 1. Leitura
UTF-8, com troca de bytes inválidos por `�`. Aceita `.gz`. Vários arquivos são lidos como uma sequência, na ordem definida pelo usuário (sugestão: do mais antigo para o mais novo).

### 2. Limpeza
- Remove cores ANSI, tanto com o byte ESC quanto na forma `#033[...m`, usada pelo rsyslog.
- Troca `#011` por tabulação.
- Troca o caractere nulo por `�`. Uma queda de energia pode deixar bytes zerados no log, e o PostgreSQL não os aceita.
- Ignora linhas em branco.
- O número da linha é sempre o do arquivo original.

### 3. Cabeçalho do syslog
Dois formatos, detectados linha a linha:

| Formato | Exemplo | Expressão |
|---|---|---|
| Tradicional | `Sep  7 21:40:01 host proc[123]: corpo` | `^([A-Z][a-z]{2}) {1,2}(\d{1,2}) (\d{2}):(\d{2}):(\d{2}) (\S+) ([^\s\[:]+)(?:\[(\d+)\])?: ?(.*)$` |
| ISO 8601 | `2026-09-07T21:40:01.101532-03:00 host proc[123]: corpo` | `^(\d{4}-\d{2}-\d{2}T\S+) (\S+) ([^\s\[:]+)(?:\[(\d+)\])?: ?(.*)$` |

O horário é o local do equipamento. No formato ISO, o deslocamento é descartado.

**Ano.** O formato tradicional não traz o ano. O usuário informa a data de referência (sugestão: data de modificação do arquivo). Uma queda de mais de 6 meses entre linhas seguidas (Dez para Jan) é virada de ano. A última linha recebe o maior ano que não passe da data de referência mais um dia; as anteriores são ajustadas pelas viradas. Isso exige uma leitura prévia só dos meses.

- Uma **subida** de mais de 6 meses (Jan para Dez) é a volta ao ano anterior. Assim, linhas fora de ordem ou um relógio atrasado na noite da virada não contam dois anos. Em troca, um log com mais de 6 meses de silêncio dentro do mesmo ano é datado errado.
- Se houver `Feb 29`, vale o maior ano que também torne essa data possível.
- As linhas em formato ISO já trazem o ano e não participam da conta.

**Linha sem cabeçalho.** Inclui a que tem data ou hora impossível (`Sep 31`, `25:00:00`). Junta-se ao evento anterior como continuação. Se não houver anterior, entra em `linhasSemCabecalho`.

**`message repeated N times: [ ... ]`.** O corpo passa a ser o conteúdo dos colchetes e `repeticoes` recebe N. O evento continua sendo um só nas contagens.

### 4. Cabeçalho interno
O primeiro que casar define os campos, o nível e a mensagem.

### 5. Agrupamento
Conforme `02-regras-json.md`. Cada origem tem no máximo um grupo aberto por agrupamento. Um evento só é liberado quando se sabe que nada mais entrará nele; a ordem de saída é a da primeira linha.

O intervalo vence com qualquer linha do log, mesmo que a origem não escreva mais. Cada host é medido pelo próprio relógio, para que relógios diferentes não partam um grupo: conta a partir da primeira linha dele depois da última do grupo. Assim, ficam em memória só os eventos que vêm depois de um que ainda está aberto.

O grupo `inicio_fim` registra `fechamento`: `fim`, `limite`, `intervalo` ou `fim_do_log`. Um panic real costuma acabar em `fim_do_log`, porque a máquina para. Se o log continuar depois do reinício, o fechamento é `intervalo`.

### 6. Regras
Aplica a primeira que casar. Sem regra, o evento fica com categoria `NAO_RECONHECIDO` e a severidade do nível; sem nível, ou com nível fora da tabela, `INFO`.

### 7. Heartbeats
`limite = intervaloSegundos + toleranciaSegundos`. Para cada série (host mais `chave`):

| Tipo | Condição |
|---|---|
| `interrupcao` | Distância entre duas ocorrências maior que `limite` |
| `atraso_no_inicio` | Distância entre o início do log e a primeira ocorrência maior que `limite` |
| `nao_voltou` | Distância entre a última ocorrência e o fim do log maior que `limite` |
| `nunca_ocorreu` | Nenhuma ocorrência em nenhum host, e o log dura mais que `limite`. É uma falha só, com `chave` vazia |

- `ocorrenciasPerdidas = max(1, arredonda(segundos / intervaloSegundos) - 1)`.
- `logSemLinhas` é verdadeiro quando não há **nenhuma** linha no log inteiro dentro do buraco. Isso separa "a tarefa parou" de "o equipamento ou o log parou". As linhas nos mesmos segundos do começo e do fim do buraco não contam.
- Se o horário andar para trás (ajuste de relógio), a distância negativa não gera falha. Para `atraso_no_inicio` e `nao_voltou`, a primeira e a última ocorrência são a de menor e a de maior horário.
- Início e fim do log são o menor e o maior horário lidos.
- As falhas saem na ordem dos heartbeats nas regras e, em cada um, por chave e horário.
- Um campo da `chave` chamado `host` aparece como `campo.host`, para não esconder o host do syslog.

**Sugestão de intervalo.** A mediana das distâncias entre ocorrências, com tolerância de 50% do intervalo e mínimo de 2 s. Cada série é medida separadamente, e as distâncias negativas ficam de fora.

### 8. Rajadas
Janela que começa na primeira ocorrência. Ao fechar uma rajada, a busca segue da ocorrência seguinte. Uma ocorrência a exatos `janelaSegundos` do início ainda conta. `message repeated` conta como uma ocorrência. As rajadas saem na ordem das regras e, em cada uma, por horário.

## Relatório compacto

`ResultadoAnalise` é serializado no formato de `examples/syslog-orangepi.esperado.json`. Campos sem valor não aparecem, e estes só aparecem quando preciso:

- `cortados`: cada lista, e os valores de cada distribuição, têm no máximo 1.000 itens. Este campo diz quantos ficaram de fora. Em `distribuicoes.<regra>`, são ocorrências. Os totais são sempre exatos, e todos os eventos saem pelo `ConsumidorEventos`.
- `arquivo`, em `grupos` e `naoReconhecidos`: posição do arquivo da primeira linha, a partir de 0, quando a análise tem mais de um arquivo.

Também há uma versão em texto, com teto de 500 tokens estimados (caracteres / 4), nesta ordem até acabar o espaço: totais, falhas `CRITICO`, heartbeats, grupos, rajadas, erros listados, distribuições e não reconhecidos. Cada seção mostra até 5 itens e quantos faltam, para uma não tirar o lugar das outras. "Erros listados" são as frases das regras `listar`, de qualquer severidade. As frases só existem no resultado em memória, não no JSON, então o texto é gerado ao fim da análise.

## Linha de comando

```
java -jar target/quarkus-app/quarkus-run.jar analisar --regras REGRAS.json [--data AAAA-MM-DD] [--texto] ARQUIVO...
```

Não inicia o Quarkus: não abre porta nem precisa do banco. Sem `--data`, vale a data de modificação do último arquivo. O relatório vai para a saída padrão; avisos e erros, para a saída de erros. Códigos de saída: 0 (sucesso), 1 (regras inválidas ou falha de leitura) e 2 (uso incorreto).

## Resultado esperado do exemplo

Com `examples/orangepi.regras.json`, `examples/syslog-orangepi.log` e data de referência 2026-09-08, a saída deve ser igual ao arquivo esperado, sem depender da ordem das chaves. O exemplo cobre:

- stack trace Java com uma linha do CRON no meio;
- oops do kernel;
- `hb_interface` parado entre 21:52:07 e 21:57:37;
- `hb_gpio` que para às 22:04:58 e não volta;
- rajada de 4 erros de link em 2 s;
- duas linhas não reconhecidas de propósito, úteis para testar o assistente.

Outros casos: `syslog-virada-de-ano.log` (referência 2027-01-02: duas linhas em 2026 e uma em 2027) e `syslog-formato-iso.log`.
