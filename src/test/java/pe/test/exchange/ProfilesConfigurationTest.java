package pe.test.exchange;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Perfiles: configuración de desarrollo y producción")
class ProfilesConfigurationTest {

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @DisplayName("Perfil por defecto (prod)")
    class PerfilPorDefecto {

        @Autowired
        private Environment environment;

        @Test
        @DisplayName("Sin perfil explícito se activa prod")
        void testDefaultProfile_ActivaProduccion() {
            assertThat(environment.getActiveProfiles()).isEmpty();
            assertThat(environment.getDefaultProfiles()).containsExactly("prod");
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("prod")
    @DisplayName("Perfil prod")
    class PerfilProduccion {

        @LocalServerPort
        private int port;

        @Autowired
        private Environment environment;

        @Test
        @DisplayName("La consola H2 no está disponible")
        void testH2Console_NoDisponibleEnProduccion() throws Exception {
            assertThat(environment.getProperty("spring.h2.console.enabled", Boolean.class)).isFalse();
            assertThat(consultar(port, "/h2-console/")).isEqualTo(404);
        }

        @Test
        @DisplayName("Los logs SQL están desactivados")
        void testShowSql_DesactivadoEnProduccion() {
            assertThat(environment.getProperty("spring.jpa.show-sql", Boolean.class)).isFalse();
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("dev")
    @DisplayName("Perfil dev")
    class PerfilDesarrollo {

        @LocalServerPort
        private int port;

        @Autowired
        private Environment environment;

        @Test
        @DisplayName("La consola H2 está disponible")
        void testH2Console_DisponibleEnDesarrollo() throws Exception {
            assertThat(environment.getProperty("spring.h2.console.enabled", Boolean.class)).isTrue();
            assertThat(consultar(port, "/h2-console/")).isEqualTo(200);
        }

        @Test
        @DisplayName("Los logs SQL están activados")
        void testShowSql_ActivadoEnDesarrollo() {
            assertThat(environment.getProperty("spring.jpa.show-sql", Boolean.class)).isTrue();
        }
    }

    private static int consultar(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
