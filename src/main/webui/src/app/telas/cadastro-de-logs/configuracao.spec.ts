import { comando, configuracao, linhaDoCron } from './configuracao';

const LOG = { nome: 'syslog_atanasio', caminho: '/var/log/syslog' };

describe('configuração do enviador', () => {
  it('usa o nome do log no estado, para dois logs não dividirem o marcador', () => {
    expect(configuracao(LOG, 'abc', ' http://10.8.0.1:8080 ')).toBe(
      'servidor=http://10.8.0.1:8080\nchave=abc\narquivo=/var/log/syslog\n' +
        'estado=/var/lib/logspec/syslog_atanasio.estado\n',
    );
  });

  it('sem endereço, deixa claro o que falta preencher', () => {
    expect(configuracao(LOG, 'abc', '')).toContain('servidor=http://ENDERECO-DO-SERVIDOR:8080\n');
  });

  it('escapa a barra invertida do caminho', () => {
    expect(configuracao({ ...LOG, caminho: '/a\\b' }, 'c', '')).toContain('arquivo=/a\\\\b\n');
  });

  it('o mesmo comando serve no cron e à mão', () => {
    expect(comando(LOG)).toBe(
      'java -Xmx64m -jar /opt/logspec/enviador.jar /etc/logspec/syslog_atanasio.properties',
    );
    expect(linhaDoCron(LOG)).toBe(`*/5 * * * * ${comando(LOG)} > /dev/null`);
  });
});
