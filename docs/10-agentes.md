# 10. Agentes para manter as regras

**Situação:** proposta, planejada nos sprints 18 a 22. Nada daqui existe ainda, a não ser o que a tabela "O que já existe" diz. As decisões A1 a A12, no fim, recebem número definitivo em `08-decisoes.md` no sprint que as implementar.

## Por que

O sistema está na etapa piloto. Cada regra que falta é achada, pedida, conferida e salva pela pessoa. Em produção, programas são atualizados e máquinas entram, e a lista de mensagens sem regra volta a crescer. Esta é a primeira evolução: cinco agentes preparam as regras, e a pessoa só revisa e decide.

| Agente | Usa o modelo? | O que faz | Sprint |
|---|---|---|---|
| **Coordenador** | Não | Escolhe o próximo grupo de mensagens, chama um agente por vez, conta tentativas e decide parar | 20 |
| **Analista** | Sim | Diz quais mensagens são do mesmo tipo, o que significam e o que varia | 22 |
| **Autor de regra** | Sim | Escreve a regra em partes e corrige a partir do erro | já existe |
| **Validador** | Não | Valida o formato e testa em todas as mensagens do grupo | já existe |
| **Conflitos** | Não | Compara a regra com todas as outras do conjunto | 19 |

"Agente" aqui é um papel com entrada e saída definidas, dentro do mesmo aplicativo. Não há biblioteca de agentes, e o modelo não escolhe o próximo passo nem chama ferramentas.

## O que já existe

| Peça | Onde | Falta |
|---|---|---|
| Mensagens sem regra agrupadas, da mais frequente para a menos | `EventosDoLog.semRegra` | Nada |
| Autor de regra, com até 3 tentativas | `Sugeridor`, `ConversaDeSugestao`, `ConversorDeSugestao` | Receber o parecer do Analista e os erros de conflito |
| Validador | `AvaliadorDeSugestao` | Nada |
| Conflitos | Só `REGRA_ENCOBERTA`, para regra anterior que aceita qualquer texto, e o aviso de que outra regra já reconhece as mensagens escolhidas | Comparar todas as regras |
| Abrir a sugestão no editor, sem salvar | tela Regras, `?sugestao=` | O mesmo para uma proposta gravada |
| Aplicar a regra a linhas antigas | `Reprocessamento` | Nada |

## O ciclo

```
Mensagens sem regra ─► Coordenador ─► Analista ─► Autor ─► Validador ─► Conflitos
        ▲                                           ▲          │            │
        │                                           └──────────┴────────────┤ erro exato, até 3 tentativas
        │                                                                   ▼ liberada
        └── reprocessar ◄── versão nova ◄── pessoa revisa ◄── fila de revisão
```

1. Uma **rodada** começa sozinha uma vez por dia para cada log com mensagens sem regra, ou quando a pessoa pede para um log e um período.
2. O Coordenador lê os grupos sem regra, do mais frequente para o menos.
3. Antes de chamar o modelo, testa o grupo na **versão mais nova** do conjunto e nas propostas já liberadas. Os eventos guardam a versão com que foram processados, então uma regra salva depois pode já os reconhecer. Se todas as mensagens casarem, o grupo termina como `JA_COBERTO`, sem gastar o modelo.
4. O Autor escreve, o Validador testa e Conflitos compara. Um erro em qualquer um dos dois volta ao Autor. As 3 tentativas são do grupo, e não de cada agente.
5. A proposta entra na fila de revisão, e o Coordenador passa ao próximo grupo **sem esperar a pessoa**.
6. A pessoa revisa no editor e salva. A tela oferece reprocessar o período.

### Situações

| Rodada | Significado |
|---|---|
| `EM_ANDAMENTO` | Há grupo sendo tratado |
| `PAUSADA` | O LM Studio não responde, ou a pessoa pausou. O motivo fica gravado |
| `CONCLUIDA` | A fila acabou ou chegou ao máximo de grupos |
| `CANCELADA` | A pessoa cancelou. As propostas prontas continuam |

| Grupo | Significado |
|---|---|
| `NA_FILA` | À espera |
| `EM_ANDAMENTO` | Com um agente |
| `PROPOSTA` | Regra liberada, com ou sem avisos, na fila de revisão |
| `COM_ERROS` | As tentativas acabaram. Vai para a revisão a melhor versão, com os erros |
| `SEM_PROPOSTA` | O modelo não devolveu nenhuma regra legível. Vai para a revisão só com as mensagens |
| `JA_COBERTO` | A versão mais nova ou outra proposta já reconhece. Falta salvar ou reprocessar |
| `ACEITA` | A pessoa salvou a regra |
| `DESCARTADA` | A pessoa recusou, com um motivo opcional |

Um grupo é identificado por log, processo e mensagem com os números trocados por `#`, como em Linhas sem regra. Um grupo `DESCARTADA`, `PROPOSTA` ou `COM_ERROS` não entra em outra rodada, até a pessoa pedir.

### Quando parar

- Regra liberada: vai para a revisão.
- 3 tentativas sem sucesso: vai para a revisão com os erros.
- Máximo de grupos da rodada: 10 por padrão.
- LM Studio fora do ar: a rodada pausa e o grupo volta para `NA_FILA`, sem gastar a tentativa. Continua quando a pessoa pedir.
- Servidor reiniciado: a rodada `EM_ANDAMENTO` continua do grupo em que estava, com as tentativas já gravadas contando.
- Cancelamento: fecha a conexão, e o LM Studio para de gerar.

### Um pedido por vez ao modelo

Hoje a sugestão e o relatório têm cada um a sua fila, e a explicação não tem nenhuma: dois pedidos podem chegar juntos ao LM Studio. Com uma rodada de muitos pedidos, isso seria comum. Todos passam a usar a mesma vez. Um pedido feito pela pessoa entra na frente da rodada, que só espera entre dois pedidos: o que já está gerando não é interrompido, e a tela diz por quem está esperando.

## Conflitos

O motor para na primeira regra que casa. Este agente testa **todas** as regras ativas em cada evento e compara quem reconhece o quê. A parte que compara fica em `motor/`, sem Quarkus nem banco.

| Conflito | Quando | Nível |
|---|---|---|
| `ENCOBERTA` | A regra casa com eventos, mas perde todos para regras testadas antes | problema |
| `REPETIDA` | Duas regras casam exatamente com os mesmos eventos | problema |
| `HEARTBEAT_AFETADO` | A regra vigiada por um heartbeat perde eventos para outra | problema |
| `CLASSIFICACAO_DIFERENTE` | As duas casam com o mesmo evento e dão severidade ou categoria diferentes | para conferir |
| `DISPUTA` | As duas casam com o mesmo evento, sem nenhum dos casos acima | para conferir |

Uma disputa pode ser de propósito: uma regra específica antes de uma geral é o uso normal da ordem. Por isso ela é mostrada, e não acusada. Cada conflito traz as regras, qual vence, quantos eventos e até 5 exemplos.

**Quem resolve**

- **Volta ao Autor:** a regra nova casa com eventos que outra regra reconhece na versão mais nova. Ele recebe as mensagens que não deveria pegar em um bloco de dados, como as que não casaram.
- **Vai para a pessoa:** o que é escolha de ordem, severidade ou qual regra manter, e qualquer conflito entre regras que já existem. Nenhum agente muda uma regra existente.

**Limites**

- Só aparecem conflitos em mensagens que existem no período ou na análise. Não encontrar não prova que não exista.
- Compara só a lista de regras. Uma mudança em cabeçalho interno ou agrupamento muda os próprios eventos, e fica de fora.
- No log contínuo não há falhas de heartbeat (`09-log-continuo.md`). `HEARTBEAT_AFETADO` diz que a regra vigiada perdeu eventos, e não calcula se haveria falha.

## Analista

Recebe as mensagens de um mesmo processo com começo parecido, escolhidas pelo servidor, e devolve um JSON plano: os grupos por número da mensagem, a explicação, a categoria e a severidade. O servidor confere: cada mensagem em um grupo só, nenhum número inventado e nenhum grupo vazio. Um grupo só é separado uma vez; se o Analista quiser separar de novo, vai para a pessoa.

Até o sprint 22, cada grupo é uma mensagem com os números trocados por `#`. `Failed password for root` e `Failed password for admin` são dois grupos: o Autor faz a primeira regra, e o segundo só termina como `JA_COBERTO` se ela tiver trocado `root` por uma variável. O Analista é o que junta os dois antes. Ele entra por último, para medir se compensa o pedido a mais ao modelo.

## Medidas

Sem números do piloto, não há como dizer depois se os agentes ajudaram. O sprint 18 começa a medir antes de qualquer agente.

| Medida | Como |
|---|---|
| Eventos sem regra por semana | Contados uma vez, quando a linha é processada pela primeira vez. Reprocessar não muda o número |
| Espera por uma regra | Da primeira ocorrência da mensagem até a regra ser salva |
| Tempo da pessoa | Do pedido da sugestão até salvar, e da abertura no editor até salvar. É tempo de relógio, e inclui pausas |
| Acerto da sugestão | Regras salvas iguais às sugeridas, sobre as regras salvas a partir de sugestão |
| Tentativas | Em qual tentativa a regra foi aprovada, e o erro das outras |

## Banco

Esboço; a migração de cada sprint decide os detalhes.

```sql
-- V6, sprint 18
sugestao (id, analise_id, log_id, conjunto_id, processo, padrao, primeira_ocorrencia, modelo, situacao,
          proposta jsonb, pedida_em, pronta_em, aberta_em, salva_em, versao_regras_id, igual)
tentativa (sugestao_id, numero, agente, pedido, resposta, laudo jsonb, inicio, fim)
medida_semanal (log_id, semana, eventos, sem_regra)

-- V7, sprint 20
rodada (id, log_id, de, ate, situacao, motivo, maximo_de_grupos, criada_em, terminada_em)
grupo_da_rodada (rodada_id, ordem, processo, padrao, ocorrencias, situacao, motivo, sugestao_id)
```

`tentativa` guarda texto do log. Ela é apagada junto com a análise ou o log, entra na cópia de segurança e nunca sai do servidor, a não ser para o LM Studio, como hoje.

## Proteções

- Nenhum agente salva regras. Toda proposta passa pelo editor e pelo clique em Salvar (regra 5 do `CLAUDE.md`).
- Validador e Conflitos são código. Um modelo não avalia o trabalho de outro.
- O texto do log vai sempre em um bloco de dados, também no Analista e nos erros de conflito (regra 6).
- O parecer do Analista é texto de um modelo que leu o log. Vai ao Autor como dado, e nunca como instrução.
- O modelo recebe só as mensagens, sem cabeçalho, máquina nem horário.

## Decisões propostas

| # | Decisão | Motivo |
|---|---|---|
| A1 | A rodada começa sozinha uma vez por dia, em horário configurável, e também por um botão | Escolha do usuário: a automação vem logo depois do piloto. Uma vez por dia, porque o modelo local fica ocupado por muito tempo |
| A2 | A rodada trata um log e um período. Análises avulsas ficam de fora | É o log contínuo que cresce em produção. Na análise, Sugerir regra continua igual |
| A3 | No máximo 10 grupos por rodada, configurável | Limita a espera e o que a pessoa tem para revisar |
| A4 | Coordenador, Validador e Conflitos são código | O controle e a aprovação precisam ser previsíveis |
| A5 | Sem biblioteca de agentes | São cinco papéis em ordem fixa. Uma dependência a mais não simplifica |
| A6 | Rodada, grupos e tentativas ficam no banco. Substitui em parte D61 | Uma rodada pode durar horas e não pode se perder em um reinício. É também de onde saem as medidas |
| A7 | As 3 tentativas são do grupo, somando Validador e Conflitos | Dá um fim previsível a cada grupo |
| A8 | Uma vez só para todos os pedidos ao modelo, com os da pessoa na frente | O LM Studio local atende bem um por vez |
| A9 | Disputa é informação, e não erro | Regra específica antes da geral é o uso normal da ordem |
| A10 | A proposta é testada de novo ao ser aberta | As regras podem ter mudado desde que ela foi feita |
| A11 | Cada regra aceita vira uma versão | O histórico mostra uma mudança por vez e dá para voltar |
| A12 | O Analista entra por último e só fica se as medidas melhorarem | Ele custa um pedido a mais ao modelo por grupo |

## Fora deste ciclo

- Rodada iniciada pela quantidade de linhas sem regra.
- Agentes que criam agrupamentos, cabeçalhos internos, heartbeats ou rajadas.
- Mudar ou apagar regras existentes.
- Salvar sem revisão, mesmo com a regra aprovada.
