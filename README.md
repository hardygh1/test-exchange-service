# Desafío Técnico – API de Tipo de Cambio

## Descripción

Microservicio en Java que convierte montos entre monedas usando el tipo de cambio en línea de [exchangerate-api.com](https://www.exchangerate-api.com) y registra cada conversión exitosa en una base de datos H2.

Expone `POST /api/conversion`, aplica **DDD con arquitectura hexagonal** (puertos y adaptadores), calcula con `BigDecimal` y protege la integración externa con **Retry** y **Circuit Breaker** (Resilience4j).

---

## Stack Tecnológico

| Tecnología | Versión |
|---|---|
| Java | 17 |
| Spring Boot | 4.0.6 |
| Spring Cloud OpenFeign | 2025.1.1 |
| Resilience4j (Retry + Circuit Breaker) | 2.3.0 |
| Spring Data JPA + H2 | En memoria |
| Bean Validation (Hibernate Validator) | Incluido |
| springdoc-openapi (Swagger UI) | 3.0.3 |
| Lombok | Incluido |
| JUnit 5, Mockito, AssertJ, MockMvc | Pruebas |
| Maven | Wrapper incluido |

---

## Arquitectura

El dominio no depende de Spring, JPA ni Feign: solo usa `java.*`. Las capas externas dependen del dominio y nunca al revés (inversión de dependencias).

```
pe.test.exchange
├── domain                      ← Reglas de negocio puras
│   ├── model                   ← CurrencyCode, Money, ExchangeRate (value objects) y Conversion (entidad)
│   ├── repository              ← Puerto ConversionRepository
│   ├── service                 ← Puerto ExchangeRateProvider
│   └── exception               ← Excepciones de dominio
├── application                 ← Casos de uso y API REST
│   ├── controller              ← ConversionController (POST /api/conversion)
│   ├── service                 ← ConversionService (orquesta el caso de uso)
│   ├── dto                     ← ConversionRequest, ConversionResponse, ErrorResponse
│   └── exception               ← GlobalExceptionHandler (errores → HTTP)
└── infrastructure              ← Adaptadores técnicos
    ├── external                ← ExchangeRateApiAdapter (Feign + Retry + Circuit Breaker)
    ├── persistence             ← ConversionRepositoryAdapter, entidad JPA y repositorio Spring Data
    └── config                  ← Clock, OpenAPI y Resilience4j
```

**Flujo de una conversión**

1. `ConversionController` valida el request con Bean Validation.
2. `ConversionService` crea los value objects `CurrencyCode` y `Money`. Si el dato es inválido, falla antes de llamar al proveedor.
3. Si las monedas son iguales usa la tasa 1 y no llama al proveedor; si no, pide la tasa al puerto `ExchangeRateProvider`.
4. `ExchangeRate.convert` calcula el monto convertido y `Conversion.create` registra la fecha en UTC.
5. El puerto `ConversionRepository` persiste la operación. Solo se guardan las conversiones exitosas.

---

## Decisiones Técnicas

| Decisión | Motivo |
|---|---|
| **Value objects inmutables** (`record`) que se validan al construirse | Un `Money` o `CurrencyCode` inválido no puede existir; las reglas viven en un solo lugar |
| **`BigDecimal` con redondeo `HALF_EVEN`** (bancario), aplicado una sola vez al final | Evita errores de punto flotante y el sesgo acumulado del redondeo hacia arriba |
| **Decimales según ISO 4217** (`Currency.getDefaultFractionDigits`) | USD/PEN usan 2, JPY 0 y KWD 3; el resultado respeta la moneda destino |
| **Se rechazan montos con más decimales de los que admite la moneda**, en lugar de redondearlos | Redondear el dinero de entrada en silencio cambiaría lo que pidió el cliente |
| **Tasa almacenada con hasta 10 decimales** | Conserva la precisión del proveedor sin escalas ilimitadas |
| **Entidad de dominio separada de la entidad JPA** | El dominio no se acopla a la persistencia; el adaptador traduce entre ambos |
| **`Persistable<UUID>` con id generado en el dominio** | Evita el `SELECT` previo de `merge` al insertar |
| **`Clock` inyectado** | La fecha de operación es determinista en las pruebas |
| **Excepciones traducidas sin causa original** | La URL de Feign contiene la API key; así nunca llega a logs ni respuestas |
| **API key por variable de entorno o `.env`** (ignorado por git) | No hay credenciales en el código ni en el repositorio |

### Manejo de errores

Todas las respuestas de error usan la misma estructura: `timestamp`, `status`, `error`, `mensaje` y `detalles`.

| Situación | HTTP |
|---|---|
| Request inválido (monto nulo, negativo o con exceso de decimales; código de moneda mal formado; JSON malformado) | 400 |
| Moneda no soportada (por la validación ISO o por el proveedor) | 400 |
| Resultado demasiado pequeño para la moneda destino | 400 |
| El proveedor falla (5xx, API key inválida, respuesta inconsistente, reintentos agotados) | 502 |
| **Circuito abierto: el proveedor está temporalmente fuera de servicio** | **503** |
| El proveedor no responde a tiempo | 504 |
| Error al persistir o error inesperado | 500 (sin exponer detalles internos) |

---

## Resiliencia

La llamada al proveedor se envuelve en **Retry → Circuit Breaker → Feign**: cada intento del Retry pasa por el Circuit Breaker, de modo que los reintentos fallidos también cuentan para abrir el circuito.

Solo se consideran **fallos transitorios** los timeouts, los errores de conexión, los HTTP 5xx y el HTTP 429. Los errores del cliente (API key inválida, moneda no soportada) **no se reintentan ni abren el circuito**, porque repetirlos daría el mismo resultado.

### Retry

| Parámetro | Valor | Efecto |
|---|---|---|
| `max-attempts` | 3 | 1 intento inicial + 2 reintentos |
| `wait-duration` | 500 ms | Espera antes del primer reintento |
| `backoff-multiplier` | 2 | Backoff exponencial: 500 ms, 1 s |

### Circuit Breaker

| Parámetro | Valor | Efecto |
|---|---|---|
| `sliding-window-size` | 10 | Evalúa las últimas 10 llamadas |
| `minimum-number-of-calls` | 5 | No decide con menos de 5 llamadas |
| `failure-rate-threshold` | 50 % | Se abre si fallan la mitad o más |
| `wait-duration-in-open-state` | 30 s | Tiempo que responde 503 sin llamar al proveedor |
| `permitted-calls-in-half-open-state` | 2 | Llamadas de prueba antes de cerrarse o volver a abrirse |

Estados: **CERRADO** (normal) → **ABIERTO** (responde 503 al instante y no consume el proveedor) → **SEMIABIERTO** (deja pasar 2 llamadas de prueba) → **CERRADO** si tienen éxito, o **ABIERTO** de nuevo si fallan.

Los valores están en `application.yaml` bajo `exchange-rate.resilience` y se cargan con `@ConfigurationProperties` (`ResilienceProperties`). Los reintentos y los cambios de estado del circuito quedan en los logs.

---

## Configuración por Entornos

| Archivo | Contenido |
|---|---|
| `application.yaml` | Configuración común: datasource, JPA, Feign (timeouts), proveedor y resiliencia |
| `application-dev.yaml` | Consola H2 habilitada, logs SQL (`show-sql` y `format_sql`) y log `DEBUG` de la aplicación |
| `application-prod.yaml` | Consola H2 deshabilitada, sin logs SQL y logs de Hibernate en `WARN` |

**El perfil por defecto es `prod`** (`spring.profiles.default`). Así, si alguien olvida indicar el perfil, la consola H2 y los logs SQL quedan desactivados. El perfil `dev` se activa de forma explícita.

---

## Cómo Ejecutar

Requiere `EXCHANGE_RATE_API_KEY` con una API key de [exchangerate-api.com](https://www.exchangerate-api.com). Sin ella la aplicación no arranca. Se puede definir de dos formas:

**Opción 1 – archivo `.env`** (recomendada en local). Copiar `.env.example` como `.env` en la raíz del proyecto y completar la key. `application.yaml` lo importa con `spring.config.import: optional:file:.env[.properties]`. El archivo `.env` está en `.gitignore` y no se versiona.

**Opción 2 – variable de entorno.** Tiene prioridad sobre el `.env`.

```powershell
$env:EXCHANGE_RATE_API_KEY = "tu-api-key"
```

```bash
export EXCHANGE_RATE_API_KEY=tu-api-key
```

**Levantar en desarrollo** (consola H2 y logs SQL):

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

**Levantar en producción** (perfil por defecto):

```bash
./mvnw spring-boot:run
```

La aplicación levanta en `http://localhost:8080`.

| Recurso | URL | Perfil |
|---|---|---|
| API | `POST http://localhost:8080/api/conversion` | Todos |
| Swagger UI | `http://localhost:8080/swagger-ui.html` | Todos |
| Consola H2 | `http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:mem:testdb`, usuario `sa`, password `password`) | Solo `dev` |

---

## API

**Request**

```json
{
  "monto": 100,
  "monedaOrigen": "USD",
  "monedaDestino": "PEN"
}
```

**Response 200**

```json
{
  "monto": 100.00,
  "montoConvertido": 348.40,
  "monedaOrigen": "USD",
  "monedaDestino": "PEN",
  "tipoCambio": 3.4840
}
```

**Response 400**

```json
{
  "timestamp": "2026-12-24T15:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "mensaje": "La solicitud contiene datos inválidos",
  "detalles": ["monto: debe ser mayor que cero"]
}
```

Cada conversión exitosa se guarda en la tabla `conversion` con: id (UUID), monto original, moneda origen, moneda destino, tipo de cambio aplicado, monto convertido y fecha de la operación (UTC).

---

## Pruebas

Las pruebas no requieren una API key real: el proveedor externo se simula con Mockito.

```bash
./mvnw clean verify
```

| Tipo | Clases | Qué validan |
|---|---|---|
| Dominio (unitarias) | `CurrencyCodeTest`, `MoneyTest`, `ExchangeRateTest`, `ConversionTest` | Validaciones de los value objects, conversión con `BigDecimal`, redondeo `HALF_EVEN`, decimales por moneda |
| Aplicación (Mockito) | `ConversionServiceTest` | Orquestación del caso de uso; que no se registre nada cuando algo falla |
| Adaptador externo | `ExchangeRateApiAdapterTest` | Traducción de las respuestas y errores del proveedor; que la API key no se exponga |
| Resiliencia | `ExchangeRateApiAdapterResilienceTest`, `ResilienceConfigTest` | Reintentos, errores que no se reintentan, apertura, semiapertura, recuperación y reapertura del circuito |
| Persistencia (`@DataJpaTest`) | `ConversionRepositoryAdapterTest` | Persistencia en H2 sin perder precisión |
| API (`@WebMvcTest`) | `ConversionControllerTest` | Contrato HTTP y códigos 200, 400, 405, 415, 500, 502, 503 y 504 |
| Integración (`@SpringBootTest`) | `ConversionIntegrationTest` | Flujo completo con H2 y documentación OpenAPI |
| Perfiles | `ProfilesConfigurationTest` | Consola H2 y logs SQL activos solo en `dev`; `prod` como perfil por defecto |

Los métodos siguen la convención `test<MétodoProbado>_<Escenario>` y tienen un `@DisplayName` en español.

### Evidencia de ejecución

Resultado de `./mvnw clean verify`:

| Métrica | Resultado |
|---|---|
| Métodos de prueba | 102 |
| Pruebas ejecutadas (incluye casos parametrizados) | 141 |
| Exitosas | 141 |
| Fallidas | 0 |
| Con error | 0 |
| Omitidas | 0 |
| Resultado | `BUILD SUCCESS` |

```
[INFO] Tests run: 141, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Los reportes detallados quedan en `target/surefire-reports/` después de ejecutar el build.
