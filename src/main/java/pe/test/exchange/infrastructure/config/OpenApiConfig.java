package pe.test.exchange.infrastructure.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI exchangeServiceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Exchange Service API")
                .description("Conversión de montos entre monedas con tipo de cambio en línea")
                .version("v1"));
    }
}
