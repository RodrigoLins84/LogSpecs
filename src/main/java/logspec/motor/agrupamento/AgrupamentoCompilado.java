package logspec.motor.agrupamento;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.Trecho;
import logspec.motor.padrao.Casamento;
import logspec.motor.padrao.CompiladorPadrao;
import logspec.motor.padrao.PadraoCompilado;

/** Agrupamento com os trechos prontos para uso. Imutável. */
public final class AgrupamentoCompilado {

    private final Agrupamento agrupamento;
    private final List<PadraoCompilado> continuacao;
    private final List<PadraoCompilado> inicio;
    private final List<PadraoCompilado> fim;

    public AgrupamentoCompilado(Agrupamento agrupamento) {
        this.agrupamento = agrupamento;
        this.continuacao = compilar(agrupamento.continuacao());
        this.inicio = compilar(agrupamento.inicio());
        this.fim = compilar(agrupamento.fim());
    }

    public String id() {
        return agrupamento.id();
    }

    Agrupamento.Modo modo() {
        return agrupamento.modo();
    }

    boolean valePara(String processo) {
        return agrupamento.processos().contains(processo);
    }

    /** O primeiro trecho de {@code continuacao} que casar. */
    Optional<Casamento> continuacao(String corpo) {
        return primeiro(continuacao, corpo);
    }

    /** Onde estão as variáveis do trecho de {@code continuacao} que casa com o corpo. */
    public Map<String, PadraoCompilado.Posicao> posicoes(String corpo) {
        return continuacao.stream().filter(t -> t.casar(corpo).isPresent()).findFirst()
                .map(t -> t.posicoes(corpo)).orElse(Map.of());
    }

    boolean cheio(int linhas) {
        return linhas >= agrupamento.maxLinhas();
    }

    /** Vale nos dois sentidos: um recuo grande do relógio também separa. */
    boolean separa(LocalDateTime ultimo, LocalDateTime agora) {
        return Duration.between(ultimo, agora).abs()
                .compareTo(Duration.ofSeconds(agrupamento.intervaloMaxSegundos())) > 0;
    }

    boolean inicia(String mensagem) {
        return primeiro(inicio, mensagem).isPresent();
    }

    boolean termina(String mensagem) {
        return primeiro(fim, mensagem).isPresent();
    }

    private static List<PadraoCompilado> compilar(List<Trecho> trechos) {
        return trechos.stream().map(t -> CompiladorPadrao.compilar(t.padrao(), t.casar())).toList();
    }

    private static Optional<Casamento> primeiro(List<PadraoCompilado> trechos, String texto) {
        return trechos.stream().map(t -> t.casar(texto)).flatMap(Optional::stream).findFirst();
    }
}
