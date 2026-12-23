# Sprint 9: LM Studio: conexão e explicação

**Objetivo:** Conectar ao modelo local e explicar mensagens.

## Leia antes

- docs/05-assistente-lm-studio.md (Conexão e Função 1)

## Tarefas

- [ ] 9.1 Cliente HTTP com tempo limite e sem redirecionamento
- [ ] 9.2 Tela Configurações com teste de conexão e lista de modelos
- [ ] 9.3 Função Explicar, com cancelamento
- [ ] 9.4 Servidor falso para os testes
- [ ] 9.5 Botões desativados com motivo quando não houver conexão

## Critérios de aceite

- [ ] Com o LM Studio desligado, o resto do sistema funciona e a mensagem diz o que fazer
- [ ] Resposta com HTML aparece como texto
- [ ] Demora além do limite não trava a interface
- [ ] **Manual:** explicar uma linha com um modelo real

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
