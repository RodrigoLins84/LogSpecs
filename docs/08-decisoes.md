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
| D9 | Sem login, só em `127.0.0.1` | Uso local por uma pessoa. Rever antes de abrir para a rede |
| D10 | Modelo recebe um schema plano | Modelos locais pequenos erram em estruturas aninhadas |
| D11 | Sem classificação por palavras soltas | No logspec anterior, "fail" em "fail Over" virava erro |

## Pontos de atenção

- **Prazo do Angular 21:** as correções de segurança acabam em junho de 2027. Antes disso, escolher entre a licença do PrimeNG 22 (há uma gratuita com limites de tamanho e receita), uma continuação livre do PrimeNG 21 ou outra biblioteca.
- **Quinoa:** no Sprint 0, confirmar a versão compatível com o Quarkus 3.40. Plano B: gerar o Angular com o `frontend-maven-plugin` e copiar para `META-INF/resources`.

## Ideias para depois

Leitura contínua, syslog pela rede, alertas externos, comparação entre dias, agrupamentos sugeridos pelo modelo, importação dos `.logspec.xml` antigos.
