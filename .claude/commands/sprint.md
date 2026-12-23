---
description: Executa um sprint do projeto. Uso - /sprint 3
argument-hint: <número do sprint>
---

Execute o sprint $ARGUMENTS.

1. Leia `sprints/PROGRESSO.md`. Se o sprint anterior não estiver concluído, avise e pare.
2. Leia o arquivo de `sprints/` cujo nome começa com o número $ARGUMENTS (dois dígitos) e todos os documentos que ele cita em "Leia antes".
3. Mostre um plano curto: arquivos que vai criar ou mudar, ordem e dúvidas. **Espere a aprovação.**
4. Implemente tarefa por tarefa. Escreva o teste junto com o código e faça um commit por tarefa.
5. Rode todos os comandos de verificação do sprint e corrija o que falhar. Não enfraqueça testes nem mude resultados esperados.
6. Atualize `sprints/PROGRESSO.md`: situação, data, o que ficou pendente e decisões tomadas.
7. Termine com um resumo: critérios de aceite atendidos, como testar à mão e o que não foi verificado.
