import { HttpErrorResponse } from '@angular/common/http';
import { mensagemDeErro } from './erros';

describe('mensagemDeErro', () => {
  it.each([
    [{ status: 409, error: { detail: 'Está em processamento' } }, 'Está em processamento'],
    [{ status: 400, error: '{"detail":"Falta o campo"}' }, 'Falta o campo'],
    [{ status: 500, error: '<html>' }, 'O servidor respondeu com o erro 500.'],
    [{ status: 413, error: null }, 'O envio passou do limite de 1 GB.'],
  ])('%o', (resposta, texto) => {
    expect(mensagemDeErro(new HttpErrorResponse(resposta))).toBe(texto);
  });

  it('explica o servidor parado, mesmo embrulhado pelo rxResource', () => {
    const erro = new HttpErrorResponse({ status: 0 });
    expect(mensagemDeErro(new Error('x', { cause: erro }))).toContain('não respondeu');
  });
});
