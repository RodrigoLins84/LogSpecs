package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemessaTest {

    private static final String ARQUIVO = "9f".repeat(32);
    private static final LocalDateTime INICIO = LocalDateTime.parse("2026-09-07T21:40:00");

    @TempDir
    Path pasta;

    private final ByteArrayOutputStream saida = new ByteArrayOutputStream();
    private ServidorFalso servidor;
    private Estado estado;

    @BeforeEach
    void preparar() throws Exception {
        servidor = new ServidorFalso();
        estado = new Estado(pasta.resolve("a.estado"));
    }

    @AfterEach
    void encerrar() {
        servidor.close();
    }

    @Test
    void cadaPaginaContinuaDoMarcadorDaAnterior() throws Exception {
        servidor.responder(200, marcador(2000)).responder(200, marcador(3000));
        Remessa.Resultado resultado = enviar("x\n".repeat(1500), 0, null);

        assertTrue(resultado.completo());
        assertEquals(marcador(3000), estado.ler());
        var primeira = servidor.pedidos.get(0);
        assertFalse(primeira.has("marcadorAnterior"));
        assertEquals("2026-09-07T21:40", primeira.get("dataReferencia").asText());
        assertEquals(1000, primeira.get("linhas").size());
        assertEquals(2000, primeira.get("posicao").asLong());
        var segunda = servidor.pedidos.get(1);
        assertFalse(segunda.has("dataReferencia"));
        assertEquals(2000, segunda.get("marcadorAnterior").get("posicao").asLong());
        assertEquals(500, segunda.get("linhas").size());
        assertEquals("Bearer segredo", servidor.chaves.get(0));
    }

    @Test
    void falhaPassageiraEhTentadaDeNovo() throws Exception {
        servidor.responder(503, "").responder(0, "").responder(500, "{\"detail\":\"x\"}").responder(200, marcador(2));
        assertTrue(enviar("x\n", 0, null).completo());
        assertEquals(4, servidor.pedidos.size());
        assertEquals(1, servidor.pedidos.stream().distinct().count());
    }

    @Test
    void desisteDepoisDeQuatroTentativas() {
        for (int i = 0; i < 5; i++) {
            servidor.responder(500, "{\"detail\":\"sem disco\"}");
        }
        String erro = assertThrows(FalhaException.class, () -> enviar("x\n", 0, null)).getMessage();
        assertTrue(erro.contains("500: sem disco"), erro);
        assertEquals(ClienteDoServidor.TENTATIVAS, servidor.pedidos.size());
    }

    @Test
    void chaveErradaNaoEhTentadaDeNovo() {
        servidor.responder(401, "{\"detail\":\"A chave\\nfalta\"}");
        String erro = assertThrows(FalhaException.class, () -> enviar("x\n", 0, null)).getMessage();
        assertTrue(erro.contains("401: A chave falta"), erro);
        assertFalse(erro.contains("segredo"), erro);
        assertEquals(1, servidor.pedidos.size());
    }

    @Test
    void conflitoDevolveOMarcadorDoServidor() throws Exception {
        servidor.responder(409, marcador(40));
        Remessa.Resultado resultado = enviar("x\n", 10, marcador(10));
        assertFalse(resultado.completo());
        assertFalse(resultado.avancou());
        assertEquals(marcador(40), resultado.marcador());
        assertEquals(marcador(40), estado.ler());

        servidor.responder(409, "{\"status\":409}");
        resultado = enviar("x\n", 10, marcador(10));
        assertFalse(resultado.completo());
        assertNull(resultado.marcador());
        assertNull(estado.ler());
    }

    @Test
    void outroServidorNoEndereco() {
        servidor.responder(200, "<html>");
        assertThrows(FalhaException.class, () -> enviar("x\n", 0, null));
        servidor.responder(200, "{}");
        assertThrows(FalhaException.class, () -> enviar("x\n", 0, null));
    }

    @Test
    void servidorDesligado() {
        URI endereco = servidor.endereco();
        servidor.close();
        String erro = assertThrows(FalhaException.class, () -> cliente(endereco).marcador()).getMessage();
        assertTrue(erro.contains(endereco.toString()), erro);
    }

    private Remessa.Resultado enviar(String conteudo, long inicio, Marcador marcador) throws Exception {
        var leitor = new LeitorDeLinhas(new ByteArrayInputStream(conteudo.getBytes(StandardCharsets.UTF_8)), inicio,
                false, false);
        PrintStream texto = new PrintStream(saida, true, StandardCharsets.UTF_8);
        return new Remessa(cliente(servidor.endereco()), estado, new Relato(texto, texto))
                .enviar(leitor, ARQUIVO, marcador, INICIO);
    }

    private static ClienteDoServidor cliente(URI endereco) {
        return new ClienteDoServidor(endereco, "segredo", Duration.ofMillis(1));
    }

    private static Marcador marcador(long posicao) {
        return new Marcador(ARQUIVO, posicao, "2026-09-07T21:40:01");
    }
}
