import { computed, inject, Injectable } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { map, of, switchMap } from 'rxjs';

import { Api } from '../api/api';
import { listarModelos, obterConfiguracaoDoAssistente } from '../api/functions';
import { mensagemDeErro } from './erros';

/** Se dá para usar o modelo agora e, se não der, por quê. Só consulta o LM Studio quando uma tela pede. */
@Injectable({ providedIn: 'root' })
export class Assistente {
  private readonly api = inject(Api);

  private readonly conexao = rxResource({
    stream: () =>
      this.api.invoke(obterConfiguracaoDoAssistente).pipe(
        switchMap(({ modelo }) =>
          modelo
            ? this.api
                .invoke(listarModelos)
                .pipe(map(({ modelos }) => (modelos.includes(modelo) ? undefined : sumiu(modelo))))
            : of('Escolha um modelo em Configurações do LLM para usar o assistente.'),
        ),
        map((motivo) => ({ motivo })),
      ),
  });

  readonly verificando = this.conexao.isLoading;
  /** Por que os botões do assistente estão desativados; sem valor quando dá para usar. */
  readonly motivo = computed(() => {
    if (this.verificando()) {
      return 'Verificando a conexão com o LM Studio…';
    }
    const erro = this.conexao.error();
    return erro ? mensagemDeErro(erro) : this.conexao.value()?.motivo;
  });

  /** O LM Studio pode ter sido ligado, desligado ou configurado desde a última vez. */
  verificar(): void {
    this.conexao.reload();
  }
}

function sumiu(modelo: string): string {
  return `O modelo ${modelo} não está mais no LM Studio. Escolha outro em Configurações do LLM.`;
}
