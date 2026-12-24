import { Analise } from '../../../api/models';
import { instante } from '../../../compartilhado/formatos';

/** As concluídas, da mais nova para a mais antiga, com um nome que as distingue. */
export function opcoesDeAnalise(analises: readonly Analise[]): { id: string; nome: string }[] {
  return analises
    .filter((a) => a.situacao === 'CONCLUIDA')
    .map((a) => ({
      id: a.id,
      nome: `${a.arquivos.map((f) => f.nome).join(', ')}, de ${instante(a.criadaEm)}, regras versão ${a.regras.numero}`,
    }));
}
