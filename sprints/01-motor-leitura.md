# Sprint 1: Motor: leitura e cabeçalhos

**Objetivo:** Transformar linhas brutas em registros com horário, origem, cabeçalho interno e mensagem.

## Leia antes

- docs/02-regras-json.md (Padrão e Cabeçalhos internos)
- docs/03-motor.md (etapas 1 a 4)

## Tarefas

- [x] 1.1 Pacote `motor` sem dependência de Quarkus, com teste que falha se houver importação proibida
- [x] 1.2 Modelo Java do JSON de regras e leitura com Jackson. O Jackson fica fora do pacote `motor`
- [x] 1.3 Compilador de `padrao` para RE2/J, com todos os elementos, formatos e modos de `casar`
- [x] 1.4 Leitura, limpeza, `.gz` e vários arquivos em sequência
- [x] 1.5 Cabeçalhos tradicional e ISO, inferência de ano e `message repeated`
- [x] 1.6 Cabeçalhos internos com nível

## Critérios de aceite

- [x] Teste para cada formato de variável, com casos que casam e que não casam
- [x] `syslog-virada-de-ano.log` com referência 2027-01-02 gera 2026, 2026 e 2027
- [x] `syslog-formato-iso.log` reconhece o cabeçalho JBoss na segunda linha
- [x] A linha 1 do exemplo dá processo `standalone.sh`, PID `2609`, nível `INFO` e mensagem `lendo 48 para  pino 13`
- [x] Um padrão com muitos `texto` contra uma linha de 100 mil caracteres termina em menos de 1 s

## Verificação

`./mvnw verify`
