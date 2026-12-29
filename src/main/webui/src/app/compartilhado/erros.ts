import { HttpErrorResponse } from '@angular/common/http';
import { ProblemaHttp } from '../api/models';

/** Explicação para o usuário. A API responde Problem Details, com `detail` em português. */
export function mensagemDeErro(erro: unknown): string {
  const original = desembrulhar(erro);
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

/** O campo do pedido que a API recusou, quando o problema for de um só. */
export function campoDoErro(erro: unknown): string | undefined {
  const original = desembrulhar(erro);
  return original instanceof HttpErrorResponse ? texto(original, 'campo') : undefined;
}

/** O rxResource embrulha o que não é Error, como o HttpErrorResponse. */
function desembrulhar(erro: unknown): unknown {
  return erro instanceof Error && erro.cause !== undefined ? erro.cause : erro;
}

function detalhe(erro: HttpErrorResponse): string | undefined {
  return texto(erro, 'detail');
}

function texto(erro: HttpErrorResponse, chave: 'campo' | 'detail'): string | undefined {
  let corpo: unknown = erro.error;
  if (typeof corpo === 'string') {
    try {
      corpo = JSON.parse(corpo);
    } catch {
      return undefined;
    }
  }
  const valor = (corpo as Partial<ProblemaHttp> | null)?.[chave];
  return typeof valor === 'string' && valor ? valor : undefined;
}
