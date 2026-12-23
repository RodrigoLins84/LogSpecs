package logspec.motor.modelo;

import java.util.List;

/** Conjunto de regras no formato de {@code contracts/regras.schema.json}. Listas ausentes viram listas vazias. */
public record ConjuntoRegras(
        String versao,
        String nome,
        String descricao,
        List<CabecalhoInterno> cabecalhosInternos,
        List<Agrupamento> agrupamentos,
        List<Regra> regras,
        List<Heartbeat> heartbeats,
        List<Rajada> rajadas) {

    public ConjuntoRegras {
        cabecalhosInternos = Listas.copiar(cabecalhosInternos);
        agrupamentos = Listas.copiar(agrupamentos);
        regras = Listas.copiar(regras);
        heartbeats = Listas.copiar(heartbeats);
        rajadas = Listas.copiar(rajadas);
    }
}
