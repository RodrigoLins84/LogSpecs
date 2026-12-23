# 6. API e banco

## Banco

`contracts/banco.sql` é a migração `V1`. Mudanças posteriores entram como novas migrações do Flyway. Os eventos são gravados em lotes de 1.000.

Salvar regras cria sempre uma versão nova. Uma análise aponta para a versão usada, então resultados antigos continuam explicáveis.

## API

Base `/api`, JSON, documentada com OpenAPI. O cliente TypeScript é gerado a partir dela.

| Método e caminho | Função |
|---|---|
| `GET /conjuntos` · `POST /conjuntos` | Lista e cria conjuntos |
| `GET /conjuntos/{id}/versoes` · `GET /conjuntos/{id}/versoes/{n}` | Histórico |
| `POST /conjuntos/{id}/versoes` | Salva nova versão. Recebe `versaoBase`; responde 409 se ela não for a atual |
| `POST /regras/validar` | Valida sem salvar |
| `POST /regras/testar` | Aplica regras a até 500 linhas; devolve eventos, campos com posição e regra vencedora |
| `POST /regras/sugerir-heartbeat` | Intervalo e tolerância sugeridos para uma regra em uma análise |
| `POST /analises` | Envio `multipart`: arquivos, versão das regras, data de referência. Responde 202 |
| `GET /analises` · `GET /analises/{id}` · `DELETE /analises/{id}` | Lista, situação e exclusão (apaga também os arquivos) |
| `POST /analises/{id}/reprocessar` | Nova análise dos mesmos arquivos com outra versão das regras |
| `GET /analises/{id}/eventos` | Página com filtros: severidade, categoria, regra, processo, período, texto, só não reconhecidos |
| `GET /analises/{id}/eventos/{eventoId}` | Detalhe com todas as linhas do grupo |
| `GET /analises/{id}/relatorio` | Relatório compacto; `?formato=texto` para a versão em texto |
| `GET /analises/{id}/heartbeats` | Ocorrências e falhas para a linha do tempo |
| `POST /analises/{id}/relatorio-descritivo` | Gera com o modelo |
| `GET /assistente/modelos` · `GET /assistente/configuracao` · `PUT /assistente/configuracao` | Conexão com o LM Studio |
| `POST /assistente/explicar` · `POST /assistente/sugerir-regra` | Funções 1 e 2 |

Erros seguem o formato Problem Details (RFC 9457), com `erros[]` quando houver validação.

## Cuidados

- Nome do arquivo enviado é só rótulo. No disco, o nome é um UUID, dentro de `dados/arquivos`.
- O limite de 200 MB vale também para o conteúdo descompactado do `.gz`, multiplicado por 10.
- O endereço do LM Studio aceita só `http` e `https`, sem seguir redirecionamentos.
