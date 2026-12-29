import { Confirmation } from 'primeng/api';

/** Pergunta antes de algo que não dá para desfazer. O foco começa em Cancelar. */
export function perguntar(
  titulo: string,
  mensagem: string,
  botao: string,
  aceitar: () => void,
): Confirmation {
  return {
    header: titulo,
    message: mensagem,
    acceptLabel: botao,
    rejectLabel: 'Cancelar',
    acceptButtonProps: { severity: 'danger' },
    rejectButtonProps: { severity: 'secondary', outlined: true },
    defaultFocus: 'reject',
    accept: aceitar,
  };
}
