import { LogDeMaquina } from '../../api/models';

/** Fica no arquivo até o usuário informar o endereço: `localhost`, na outra máquina, seria ela mesma. */
export const ENDERECO_A_PREENCHER = 'http://ENDERECO-DO-SERVIDOR:8080';

type Log = Pick<LogDeMaquina, 'nome' | 'caminho'>;

/** Nos arquivos .properties do Java, a barra invertida é um escape. */
const escapar = (valor: string) => valor.replaceAll('\\', '\\\\');

export const arquivoDeConfiguracao = (log: Log) => `/etc/logspec/${log.nome}.properties`;

/** O estado tem o nome do log: dois logs na mesma máquina não podem usar o mesmo marcador. */
export function configuracao(log: Log, chave: string, servidor: string): string {
  return [
    `servidor=${escapar(servidor.trim() || ENDERECO_A_PREENCHER)}`,
    `chave=${chave}`,
    `arquivo=${escapar(log.caminho)}`,
    `estado=/var/lib/logspec/${log.nome}.estado`,
    '',
  ].join('\n');
}

/** O nome do log só tem letras, números, ponto, hífen e sublinhado: a API garante, e nada precisa de aspas. */
export function comando(log: Log): string {
  return `java -Xmx64m -jar /opt/logspec/enviador.jar ${arquivoDeConfiguracao(log)}`;
}

/** Sem o resumo, o cron só manda e-mail quando há um aviso ou um erro. */
export function linhaDoCron(log: Log): string {
  return `*/5 * * * * ${comando(log)} > /dev/null`;
}
