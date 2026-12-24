import { HttpErrorResponse } from '@angular/common/http';
import { ProblemaHttp } from '../api/models';

/** Explicação para o usuário. A API responde Problem Details, com `detail` em português. */
export function mensagemDeErro(erro: unknown): string {
  // O rxResource embrulha o que não é Error, como o HttpErrorResponse.
  const original = erro instanceof Error && erro.cause !== undefined ? erro.cause : erro;
  if (!(original instanceof HttpErrorResponse)) {
    return 'Erro inesperado na tela. Recarregue a página.';
  }
  if (original.status === 0) {
    return 'O servidor não respondeu. Confira se o logspec está em execução.';
  }
  if (original.status === 413 && !detalhe(original)) {
    return 'O envio passou do limite de 1 GB.';
  }
  return detalhe(original) ?? `O servidor respondeu com o erro ${original.status}.`;
}

function detalhe(erro: HttpErrorResponse): string | undefined {
  let corpo: unknown = erro.error;
  if (typeof corpo === 'string') {
    try {
      corpo = JSON.parse(corpo);
    } catch {
      return undefined;
    }
  }
  const texto = (corpo as Partial<ProblemaHttp> | null)?.detail;
  return typeof texto === 'string' && texto ? texto : undefined;
}
