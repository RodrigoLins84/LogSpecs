/** De onde são as linhas que vão para o modelo: uma análise ou um período de um log contínuo. */
export type Origem =
  | { readonly analiseId: string }
  | { readonly logId: string; readonly de: string; readonly ate: string };
