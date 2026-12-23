# Sprint 0: Fundação

**Objetivo:** Um aplicativo vazio que compila, testa e mostra a página Angular servida pelo Quarkus.

## Leia antes

- docs/01-visao-e-arquitetura.md
- docs/08-decisoes.md

## Tarefas

- [x] 0.1 Criar o projeto Quarkus 3.40 com REST, Jackson, Hibernate Panache, PostgreSQL, Flyway, OpenAPI, Health e Quinoa. Confirmar a versão da Quinoa; se não houver compatível, usar o plano B de `docs/08-decisoes.md`
- [x] 0.2 Criar o Angular 21.2 em `src/main/webui` com PrimeNG, tema Aura, lint e testes, nas versões exatas do `CLAUDE.md`
- [x] 0.3 Menu com as telas de `docs/07-interface.md`, ainda vazias, e rotas que sobrevivem a recarregar a página
- [x] 0.4 Migração `V1` a partir de `contracts/banco.sql`
- [x] 0.5 Escutar só em `127.0.0.1`
- [x] 0.6 GitHub Actions com backend, frontend e empacotamento

## Critérios de aceite

- [x] `./mvnw quarkus:dev` abre a interface em http://localhost:8080
- [x] `/q/health` responde `UP` com o banco ligado
- [x] `java -jar target/quarkus-app/quarkus-run.jar` serve a interface sem Node
- [x] Recarregar `/regras` no navegador não dá erro 404
- [ ] `primeng` está em 21.1.x e o CI passa (versão confirmada, 21.1.10; o CI só foi reproduzido localmente, porque o repositório não tem remoto)

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
