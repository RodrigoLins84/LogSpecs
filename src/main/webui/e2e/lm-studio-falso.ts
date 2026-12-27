import { createServer, Server, ServerResponse } from 'node:http';
import { AddressInfo } from 'node:net';

export const MODELO = 'gemma-de-teste-12b';

/** Imita o LM Studio para os testes no navegador. Quem o chama é o servidor do logspec. */
export class LmStudioFalso {
  /** `undefined`: aceita o pedido e não responde. */
  resposta: string | undefined = 'Resposta de teste';
  /** Respostas dos próximos pedidos, antes de voltar a {@link resposta}. */
  proximas: string[] = [];
  pedidos: string[] = [];
  /** Pedidos em que o logspec fechou a conexão antes da resposta. */
  desistencias = 0;
  endereco = '';

  private constructor(private readonly servidor: Server) {}

  static async abrir(): Promise<LmStudioFalso> {
    const servidor = createServer();
    const falso = new LmStudioFalso(servidor);
    servidor.on('request', (pedido, resposta) => {
      let corpo = '';
      pedido.on('data', (parte: Buffer) => (corpo += parte.toString()));
      pedido.on('end', () => {
        if (pedido.url === '/v1/models') {
          json(resposta, { data: [{ id: MODELO }] });
          return;
        }
        falso.pedidos.push(corpo);
        resposta.on('close', () => (falso.desistencias += resposta.writableFinished ? 0 : 1));
        const conteudo = falso.proximas.shift() ?? falso.resposta;
        if (conteudo !== undefined) {
          json(resposta, {
            choices: [{ finish_reason: 'stop', message: { content: conteudo } }],
          });
        }
      });
    });
    await new Promise<void>((pronto) => servidor.listen(0, '127.0.0.1', pronto));
    falso.endereco = `http://127.0.0.1:${(servidor.address() as AddressInfo).port}/v1`;
    return falso;
  }

  async fechar(): Promise<void> {
    this.servidor.closeAllConnections();
    await new Promise((fim) => this.servidor.close(fim));
  }
}

function json(resposta: ServerResponse, corpo: object): void {
  resposta.setHeader('Content-Type', 'application/json');
  resposta.end(JSON.stringify(corpo));
}
