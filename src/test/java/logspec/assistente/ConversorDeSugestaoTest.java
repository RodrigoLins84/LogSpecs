package logspec.assistente;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import logspec.Api;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.motor.RegrasDeExemplo;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Severidade;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConversorDeSugestaoTest {

    private static final ObjectNode SEM_CONDICAO = JsonNodeFactory.instance.objectNode();

    @Test
    void cadaTipoUsaSoOsSeusCampos() throws Exception {
        ObjectNode quando = SEM_CONDICAO.deepCopy().put("cabecalhoInterno", "jboss");

        ConversorDeSugestao.Convertida convertida = converter("""
                {"explicacao": " É <b>isto</b> ", "id": "Senha Errada", "nome": "Senha errada",
                 "categoria": "Segurança", "severidade": "AVISO", "partes": [
                 {"tipo": "fixo", "texto": "", "nome": "x", "formato": "ip"},
                 {"tipo": "fixo", "texto": " de ", "nome": "x", "formato": "ip"},
                 {"tipo": "espaco", "texto": "z", "nome": "x", "formato": "ip"},
                 {"tipo": "variavel", "texto": "z", "nome": "Endereço do Usuário", "formato": "ip"}]}""", quando)
                .orElseThrow();

        assertEquals(Api.JSON.readTree("""
                {"id": "senha_errada", "nome": "Senha errada", "categoria": "SEGURANCA", "severidade": "AVISO",
                 "prioridade": "normal", "quando": {"cabecalhoInterno": "jboss"}, "padrao": [
                 {"tipo": "fixo", "texto": " de "}, {"tipo": "espaco"},
                 {"tipo": "variavel", "nome": "endereco_do_usuario", "formato": "ip"}]}"""), convertida.regra());
        assertEquals("É <b>isto</b>", convertida.explicacao());
        assertEquals(List.of(), convertida.erros());
    }

    @Test
    void campoRuimViraErroMasARegraAindaAbre() {
        ConversorDeSugestao.Convertida convertida = converter("""
                {"id": "123", "nome": "", "categoria": "#", "severidade": "GRAVE", "partes": [
                 {"tipo": "variavel", "nome": "9", "formato": ""}, {"tipo": "outro"}]}""", SEM_CONDICAO).orElseThrow();

        assertEquals("""
                {"id":"regra_sugerida","nome":"Regra sugerida","categoria":"APLICACAO","severidade":"DO_NIVEL",\
                "prioridade":"normal","padrao":[{"tipo":"variavel","nome":"","formato":"texto"}]}""",
                convertida.regra().toString());
        assertEquals(3, convertida.erros().size(), convertida.erros()::toString);
        assertTrue(convertida.erros().getLast().startsWith("A parte 2 "));
    }

    @Test
    void naoRepeteUmIdDoConjunto() {
        String id = "a".repeat(60);
        String resposta = "{\"id\": \"" + id + "\", \"partes\": []}";

        String novo = ConversorDeSugestao.converter(resposta, SEM_CONDICAO,
                Set.of(id, "a".repeat(58) + "_2")::contains).orElseThrow().regra().get("id").asText();

        assertEquals("a".repeat(58) + "_3", novo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Claro! Aqui está", "{\"partes\": [", "[]", "null", "{\"partes\": {}}", "ok", "{} {}"})
    void respostaQueNaoEhOJsonPedido(String resposta) {
        assertEquals(Optional.empty(), converter(resposta, SEM_CONDICAO));
    }

    @Test
    void aceitaOJsonDentroDeUmaCercaDeMarkdown() {
        assertTrue(converter("```json\n{\"partes\": []}\n```", SEM_CONDICAO).isPresent());
    }

    @ParameterizedTest
    @CsvSource({"Número da Porta,numero_da_porta", "' PID ',pid", "_9ip,ip", "日本,''", "a--b,a_b"})
    void normalizaNomes(String texto, String nome) {
        assertEquals(nome, ConversorDeSugestao.nome(texto, 40));
    }

    @Test
    void asCondicoesSaemDasLinhas() throws Exception {
        ConjuntoRegras conjunto = new LeitorRegras().ler(Files.readString(RegrasDeExemplo.ARQUIVO));
        EventoResumido nm = evento("NetworkManager", "networkmanager", null);

        assertEquals("{\"processos\":[\"NetworkManager\"],\"cabecalhoInterno\":\"networkmanager\"}",
                Condicoes.dosEventos(List.of(nm, nm), conjunto).toString());
        assertEquals("{\"processos\":[\"NetworkManager\",\"sshd\"]}",
                Condicoes.dosEventos(List.of(evento("sshd", null, null), nm), conjunto).toString());
        assertEquals("{\"processos\":[\"kernel\"],\"agrupamento\":\"falha_kernel\"}",
                Condicoes.dosEventos(List.of(evento("kernel", "sumiu", "falha_kernel")), conjunto).toString());
    }

    static EventoResumido evento(String processo, String cabecalho, String agrupamento) {
        return new EventoResumido(1, 0, 1, 1, LocalDateTime.of(2026, 9, 7, 21, 0), "h", processo, null, cabecalho,
                agrupamento, null, "NAO_RECONHECIDO", Severidade.INFO, 1, Map.of(), "m");
    }

    private static Optional<ConversorDeSugestao.Convertida> converter(String resposta, ObjectNode quando) {
        return ConversorDeSugestao.converter(resposta, quando, id -> false);
    }
}
