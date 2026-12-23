package logspec.motor;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import logspec.motor.agrupamento.Agrupador;
import logspec.motor.heartbeat.HorariosDoLog;
import logspec.motor.heartbeat.VigiaHeartbeats;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.leitura.ResumoLeitura;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.rajada.DetectorRajadas;
import logspec.motor.resultado.ColetorResultado;
import logspec.motor.resultado.ResultadoAnalise;

/** Entrada principal do motor. */
public final class Analisador {

    private Analisador() {
    }

    /**
     * @param arquivos do mais antigo para o mais novo
     * @param dataReferencia limite para descobrir o ano dos horários sem ano
     * @param saida recebe todos os eventos, sem os limites de tamanho do resultado
     */
    public static ResultadoAnalise analisar(ConjuntoRegrasCompilado regras, List<FonteLinhas> arquivos,
            LocalDate dataReferencia, ConsumidorEventos saida) throws IOException {
        ConjuntoRegras conjunto = regras.conjunto();
        HorariosDoLog horarios = new HorariosDoLog();
        VigiaHeartbeats heartbeats = new VigiaHeartbeats(conjunto.heartbeats());
        DetectorRajadas rajadas = new DetectorRajadas(conjunto.rajadas());
        ColetorResultado coletor = new ColetorResultado(conjunto.regras(), arquivos.size() > 1);
        Agrupador agrupador = new Agrupador(regras, evento -> {
            heartbeats.receber(evento);
            rajadas.receber(evento);
            coletor.receber(evento);
            saida.receber(evento);
        });
        ResumoLeitura leitura = LeitorRegistros.ler(arquivos, dataReferencia, registro -> {
            horarios.receber(registro.horario());
            agrupador.receber(registro);
        });
        agrupador.concluir();
        return coletor.concluir(leitura, horarios, heartbeats.concluir(horarios), rajadas.concluir());
    }
}
