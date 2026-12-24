import { FieldMultilineInput } from '@blockly/field-multilineinput';
import * as Blockly from 'blockly/core';

type Opcao = [string, string];

/** Troca só os espaços das pontas: no meio do texto eles já são visíveis. */
export function mostrarEspacosDasPontas(texto: string): string {
  return texto.replace(/^ +| +$/g, (espacos) => '·'.repeat(espacos.length));
}

/** Texto em que os espaços das pontas fazem diferença. O valor guarda espaços; só a exibição usa `·`. */
export class CampoTextoExato extends Blockly.FieldTextInput {
  override maxDisplayLength = 120;

  protected override getText_(): string | null {
    return this.isBeingEdited_
      ? super.getText_()
      : mostrarEspacosDasPontas(String(this.getValue() ?? ''));
  }
}

/** Um valor por linha, com os espaços das pontas visíveis. */
export class CampoLinhas extends FieldMultilineInput {
  override maxDisplayLength = 120;

  override initView(): void {
    super.initView();
    // O plugin não dá nome ao campo para o leitor de tela, como os outros campos fazem.
    this.recomputeAriaContext();
  }

  protected override getText_(): string | null {
    return this.isBeingEdited_
      ? super.getText_()
      : String(this.getValue() ?? '')
          .split('\n')
          .map(mostrarEspacosDasPontas)
          .join('\n');
  }
}

/** O campo do Blockly apaga a vírgula, e "1,5" viraria 15. */
export class CampoNumero extends Blockly.FieldNumber {
  protected override doClassValidation_(valor: string | number): number | null {
    return super.doClassValidation_(
      typeof valor === 'string' ? valor.trim().replace(',', '.') : valor,
    );
  }
}

/**
 * Lista cujas opções dependem do resto das regras. Aceita um valor que não está nela, e o mostra como inexistente:
 * o campo do Blockly o trocaria pela primeira opção sem avisar.
 */
export class CampoReferencia extends Blockly.FieldDropdown {
  constructor(
    private readonly nomes: (bloco: Blockly.Block) => readonly string[],
    private readonly vazio: string,
    config?: Blockly.FieldDropdownConfig,
  ) {
    super(Blockly.Field.SKIP_SETUP);
    if (config) {
      this.configure_(config);
    }
    this.setOptions(() => this.montarOpcoes(this.getValue() ?? '', this.nomesAtuais()));
  }

  protected montarOpcoes(valor: string, nomes: readonly string[]): Opcao[] {
    const opcoes: Opcao[] = [[this.vazio, ''], ...nomes.map((n): Opcao => [n, n])];
    if (valor && !nomes.includes(valor)) {
      opcoes.push([inexistente(valor), valor]);
    }
    return opcoes;
  }

  private nomesAtuais(): readonly string[] {
    const bloco = this.getSourceBlock();
    return bloco ? this.nomes(bloco) : [];
  }

  /** Refaz o texto mostrado depois de uma mudança fora do campo. Não muda o valor. */
  atualizar(): void {
    const antes = this.getText();
    this.doValueUpdate_(this.getValue() ?? '');
    if (this.getText() !== antes) {
      this.forceRerender();
    }
  }

  protected override doClassValidation_(valor: string): string {
    return valor;
  }

  protected override doValueUpdate_(valor: string): void {
    this.value_ = valor;
    this.getOptions(false);
    super.doValueUpdate_(valor);
  }
}

/**
 * Escolha de várias variáveis em uma lista só. O valor é a lista separada por vírgula, que um nome de variável não
 * pode ter. Cada opção acrescenta ou tira uma variável.
 */
export class CampoVariaveis extends CampoReferencia {
  protected override montarOpcoes(valor: string, nomes: readonly string[]): Opcao[] {
    const escolhidas = valor ? valor.split(',') : [];
    const nome = (n: string) => (nomes.includes(n) ? n : inexistente(n));
    return [
      [escolhidas.map(nome).join(', ') || '(nenhuma)', valor],
      ...nomes
        .filter((n) => !escolhidas.includes(n))
        .map((n): Opcao => [`Acrescentar ${n}`, [...escolhidas, n].join(',')]),
      ...escolhidas.map((n): Opcao => [
        `Tirar ${nome(n)}`,
        escolhidas.filter((e) => e !== n).join(','),
      ]),
    ];
  }
}

function inexistente(nome: string): string {
  return `${nome} (não existe)`;
}
