import { HttpClient, HttpEvent } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

import { Api } from '../../api/api';
import { enviarAnalise } from '../../api/functions';
import { Analise, Envio } from '../../api/models';

/** O cliente gerado não informa o progresso do envio, então este pedido é montado aqui. */
@Injectable({ providedIn: 'root' })
export class EnvioDeAnalise {
  private readonly http = inject(HttpClient);
  private readonly api = inject(Api);

  enviar(envio: Envio): Observable<HttpEvent<Analise>> {
    const corpo = new FormData();
    corpo.set('versaoRegrasId', envio.versaoRegrasId);
    corpo.set('dataReferencia', envio.dataReferencia);
    // A ordem dos arquivos no formulário é a ordem da análise.
    envio.arquivos.forEach((arquivo) => corpo.append('arquivos', arquivo));
    return this.http.post<Analise>(this.api.rootUrl + enviarAnalise.PATH, corpo, {
      observe: 'events',
      reportProgress: true,
    });
  }
}
