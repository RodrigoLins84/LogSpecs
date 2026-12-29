# Sprint 11: Relatório descritivo e entrega

**Situação: cancelado** pelo usuário em 29/12/2026.

**Objetivo:** Fechar a primeira versão, pronta para instalar.

## Leia antes

- docs/05-assistente-lm-studio.md (Função 3)
- docs/01-visao-e-arquitetura.md

## Tarefas

- [ ] 11.1 Relatório descritivo a partir do relatório compacto
- [ ] 11.2 Exportação em Markdown e impressão em PDF pelo navegador
- [ ] 11.3 `docker-compose.yml` com aplicativo e PostgreSQL, publicado só em `127.0.0.1`
- [ ] 11.4 Script de cópia de segurança do banco e dos arquivos, e de restauração
- [ ] 11.5 Manual de uso e de instalação
- [ ] 11.6 Revisão final de segurança e dependências

## Critérios de aceite

- [ ] O pedido ao modelo não contém linhas do log bruto
- [ ] Instalação do zero em uma máquina limpa, seguindo só o manual
- [ ] Restaurar a cópia de segurança recupera regras e análises
- [ ] Todos os critérios dos sprints anteriores continuam passando

## Verificação

`./mvnw verify`, depois `npm run lint` e `npm test` em `src/main/webui`
