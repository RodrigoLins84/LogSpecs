# 4. Editor de blocos

Uma aba por tipo de item: **Regras**, **Cabeçalhos internos**, **Agrupamentos**, **Heartbeats** e **Rajadas**. Cada item da lista abre um espaço de trabalho com um único bloco raiz.

## Blocos

| Bloco | Forma | Campos | JSON |
|---|---|---|---|
| `ls_regra` | Raiz | nome, id, categoria, severidade, prioridade, ativa, casar; entradas `QUANDO`, `PADRAO`, `RELATORIO` | item de `regras` |
| `ls_quando_processo` | Empilha em `QUANDO` | lista separada por vírgula | `quando.processos` |
| `ls_quando_cabecalho` | Empilha em `QUANDO` | lista com os cabeçalhos existentes | `quando.cabecalhoInterno` |
| `ls_quando_grupo` | Empilha em `QUANDO` | lista com os agrupamentos existentes | `quando.agrupamento` |
| `ls_fixo` | Empilha em `PADRAO` | texto | `fixo` |
| `ls_variavel` | Empilha em `PADRAO` | nome, formato, máscara (só em `data_hora`) | `variavel` |
| `ls_um_de` | Empilha em `PADRAO` | valores (um por linha), nome opcional | `um_de` |
| `ls_espaco` | Empilha em `PADRAO` | nenhum | `espaco` |
| `ls_opcional` | Empilha em `PADRAO` | entrada `ITENS` | `opcional` |
| `ls_relatorio` | Um em `RELATORIO` | ação, campo, frase | `relatorio` |
| `ls_cabecalho` | Raiz | id, processos, campo do nível; entradas `PADRAO`, `NIVEIS` | item de `cabecalhosInternos` |
| `ls_nivel` | Empilha em `NIVEIS` | nível do log, severidade | par de `niveis` |
| `ls_grupo_continuacao` | Raiz | id, processos, limites; entrada `TRECHOS` | agrupamento `continuacao` |
| `ls_grupo_inicio_fim` | Raiz | id, processos, limites; entradas `INICIO`, `FIM` | agrupamento `inicio_fim` |
| `ls_trecho` | Empilha nas entradas de trechos | casar; entrada `PADRAO` | trecho |
| `ls_heartbeat` | Raiz | nome, id, regra, chave, intervalo, tolerância, severidade | item de `heartbeats` |
| `ls_rajada` | Raiz | id, severidade mínima, janela, mínimo | item de `rajadas` |

As conexões têm tipo (`Condicao`, `Elemento`, `Relatorio`, `Nivel`, `Trecho`), para que só encaixe o que faz sentido. Um bloco solto, ou uma condição repetida, é um problema marcado no bloco e impede salvar.

Espaços no início e no fim de `ls_fixo` aparecem como `·`, porque fazem diferença.

## Conversão

Duas funções puras em TypeScript:

- `blocosParaJson(workspace)`
- `jsonParaBlocos(tipo, item)`, que devolve o estado de serialização do Blockly

Regra de ouro, testada com todos os itens do exemplo e também com itens gerados ao acaso: `blocosParaJson(jsonParaBlocos(tipo, x))` é igual a `x`.

O que o JSON distingue e o bloco não mostra fica em `block.data`: por exemplo, se `casar: "tudo"` estava escrito ou faltava. Nas listas separadas por vírgula, `\,` é uma vírgula que faz parte do valor.

Uma referência a algo que não existe continua no campo, como `jboss (não existe)`. Mudar um `id` não altera quem o usa: a validação aponta.

O JSON é a fonte da verdade. `layout` guarda só a posição do bloco raiz de cada item e pode ser descartado. O código do bloco nunca é executado: não use os geradores de JavaScript do Blockly.

## Validação

A cada mudança, com espera de 400 ms, a tela chama `POST /api/regras/validar`. O `caminho` de cada problema leva ao bloco mais específico que o contém. O item e a aba com erro também ficam marcados.

## Teste ao vivo

Ao lado dos blocos há um painel com linhas de log coladas ou trazidas de uma análise. A cada mudança, com espera de 400 ms, a interface chama `POST /api/regras/testar` e mostra:

- quais linhas casaram, com cada variável destacada na sua cor;
- os campos extraídos;
- os erros de validação, marcados no bloco correspondente;
- qual outra regra venceu, se for o caso.

O pedido leva o `id` da regra aberta. Se ela casa com um evento que outra venceu, ou se está inativa, a resposta traz em `regraTestada` o que ela extrairia, e é isso que o painel destaca.

Uma mudança cancela o pedido anterior na hora e esconde o resultado dele: só aparece a resposta às linhas e regras que estão na tela. Com erros de validação, não há teste.

O teste usa o motor do servidor. Não reimplemente as regras em TypeScript.

As linhas trazidas de uma análise vêm do arquivo original, até 500. Por padrão, só as dos eventos não reconhecidos. O teste não calcula rajadas nem falhas de heartbeat.

## Assistente de heartbeat

Na aba **Heartbeats**, o painel mede uma regra em uma análise concluída: menor intervalo, o do meio (mediana), o maior e quantos passariam do limite sugerido. **Usar a sugestão** preenche regra, séries, intervalo e tolerância no bloco, e um só desfazer volta tudo. Vale o que a análise reconheceu: uma regra nova só aparece depois de salvar e reprocessar.
