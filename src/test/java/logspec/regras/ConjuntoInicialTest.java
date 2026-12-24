package logspec.regras;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.runtime.StartupEvent;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.nio.file.Files;
import logspec.Api;
import logspec.BancoDeTeste;
import logspec.motor.RegrasDeExemplo;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class ConjuntoInicialTest {

    @Inject
    ConjuntoInicial inicial;

    @Test
    void oPrimeiroInicioCriaOExemploEOsOutrosNao() throws Exception {
        inicial.carregar(new StartupEvent());

        JsonPath conjuntos = given().get("/api/conjuntos").then().statusCode(200).extract().jsonPath();
        assertEquals(1, conjuntos.getInt("count { it.nome == 'orangepipcplus' }"));
        String id = conjuntos.getString("find { it.nome == 'orangepipcplus' }.id");
        assertEquals(Api.JSON.readTree(Files.readString(RegrasDeExemplo.ARQUIVO)), Api.JSON.readTree(
                given().get("/api/conjuntos/" + id + "/versoes/1").then().extract().asString()).get("regras"));
    }
}
