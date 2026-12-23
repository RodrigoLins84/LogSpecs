package logspec;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import io.quarkiverse.quinoa.testing.QuinoaTestProfiles;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
@TestProfile(QuinoaTestProfiles.Enable.class)
@WithTestResource(BancoDeTeste.class)
class InterfaceTest {

    @ParameterizedTest
    @ValueSource(strings = {"/", "/analises", "/analises/nova", "/analises/123", "/regras", "/configuracoes"})
    void recarregarUmaTelaDevolveAPaginaAngular(String endereco) {
        given().accept("text/html").when().get(endereco).then()
                .statusCode(200)
                .contentType("text/html")
                .body(containsString("<app-root>"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/nao-existe", "/q/nao-existe"})
    void enderecoInexistenteDaApiNaoDevolveAInterface(String endereco) {
        given().accept("text/html").when().get(endereco).then()
                .statusCode(404)
                .body(not(containsString("<app-root>")));
    }
}
