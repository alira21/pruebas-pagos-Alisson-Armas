# Taller de Pruebas: pagos

**Objetivo:** reforzar lo visto en clase sobre pruebas: unitarias con Mockito y mutation testing, integración con base de datos y pruebas de contrato.

**Stack:** Java 17 · Spring Boot 3.4 · JUnit 5 · AssertJ · Mockito · PIT · H2 · Flyway · Testcontainers (PostgreSQL 16) · Pact JVM · WireMock

```
src/main/java/com/example/payments/
├── commission/      Ejercicio A: CommissionService con tramos
├── transaction/     Ejercicio B: entidad Transaction + TransactionRepository
├── gateway/         Ejercicio C: cliente HTTP (consumidor) de /payments/authorize
└── authorization/   Ejercicio C: controlador (proveedor) de /payments/authorize
src/main/resources/db/migration/V1__create_transactions.sql
src/test/resources/pacts/checkout-service-payment-gateway.json   (contrato)
```

## Cómo ejecutar

| Qué | Comando |
|---|---|
| Todas las pruebas | `mvn test` |
| Solo el Ejercicio A | `mvn test -Dtest='Commission*,DefaultCommission*'` |
| Mutation testing (PIT) | `mvn test-compile org.pitest:pitest-maven:mutationCoverage` → reporte en `target/pit-reports/index.html` |
| Solo el Ejercicio B | `mvn test -Dtest='TransactionRepository*'` (Postgres necesita Docker abierto) |
| Solo el Ejercicio C | `mvn test -Dtest='PaymentGateway*'` |

---

## Ejercicio A: pruebas unitarias + Mockito

### Reglas de `CommissionService`

| Tramo | Rango (inclusivo) | Tasa |
|---|---|---|
| 1 | 0.01 – 1 000.00 | 2.5 % |
| 2 | 1 000.01 – 10 000.00 | 2.0 % |
| 3 | 10 000.01 en adelante | 1.5 % |

- Los tramos son **planos**: la tasa del tramo se aplica al monto completo.
- La comisión se redondea a 2 decimales con **HALF_UP**.
- Si queda por debajo de **0.50** se cobra el mínimo. Si queda por encima de **250.00** se cobra el tope. Ambas reglas se evalúan **después** de redondear.
- Se rechazan montos ≤ 0, montos con más de 2 decimales significativos y un `merchantId` vacío.
- Los tramos vienen de `CommissionTierProvider` y cada cálculo se registra en `CommissionAuditLog`. Esos dos colaboradores se simulan con **Mockito**.

### Qué se prueba (`CommissionServiceTest`, `CommissionTierTest`)

- **Límites**: 999.99 / 1000.00 / 1000.01 / 10000.00 / 10000.01. Cada borde se prueba a los dos lados, que es justo lo que mata los mutantes `>=`→`>` y `<=`→`<`.
- **Redondeo**: casos `…5` exactos que solo pasan con HALF_UP (con HALF_EVEN, 100.20 daría 2.50 y no 2.51; 1234.25 daría 24.68 y no 24.69). También se prueban un tercer decimal mayor y menor que 5, y un caso con acarreo.
- **Mínimo y tope**: los valores que redondean justo al límite (19.80 → 0.50, 16666.67 → 250.00) **no** marcan el flag. 19.59 y 16667.00 sí lo marcan.
- **Mockito**: `when(...).thenReturn(...)` para tramos vacíos, `null`, con huecos o solapados. `verifyNoInteractions` cuando la entrada es inválida. `ArgumentCaptor` para revisar lo que se audita. `verify(times(1))` y `verifyNoMoreInteractions`.

### Mutation testing con PIT
Se configura en el `pom.xml` con el grupo de mutadores **STRONGER**, un umbral de **90 %** de mutantes eliminados y **95 %** de cobertura de líneas. Si no se alcanza, el build falla.
Ejemplo de mutante que las pruebas matan: cambiar `rawFee.compareTo(MAXIMUM_FEE) > 0` por `>= 0`. Con ese cambio, 16666.67 marcaría `capApplied = true`, y la prueba espera `false`.

---

## Ejercicio B: integración con base de datos

- El esquema lo crea **Flyway** (`V1__create_transactions.sql`), con SQL portable entre H2 y PostgreSQL. Hibernate solo **valida** (`ddl-auto=validate`).
- Consultas de `TransactionRepository`:
  - `findByMerchantIdAndCreatedAtBetween…` es una consulta derivada. **`Between` es inclusivo en ambos extremos.**
  - `findInRange` usa `@Query` con un rango **semiabierto `[from, to)`**, que es lo correcto para reportes por día o mes.
  - `sumApprovedAmount` devuelve el total aprobado por comercio, con 0 en vez de `null` cuando no hay filas.
  - `findByStatusAndCreatedAtBetween(…, Pageable)` pagina los resultados, y hay además un conteo por estado.
- `AbstractTransactionRepositoryTest` reúne 12 pruebas: bordes exactos (±1 ms), rangos consecutivos sin doble conteo, filtro y orden, rango vacío o invertido, **día local de Ecuador (UTC-5) convertido a UTC**, suma, paginación, ida y vuelta de `NUMERIC(12,2)` e `Instant`, y la restricción `CHECK (amount > 0)`.
- La misma batería se ejecuta **dos veces**:
  - `TransactionRepositoryH2Test`: `@DataJpaTest` sobre H2 en memoria.
  - `TransactionRepositoryPostgresTest`: `@DataJpaTest` con `@AutoConfigureTestDatabase(replace = NONE)` y un `PostgreSQLContainer` de **Testcontainers** con `@ServiceConnection`. Si no hay Docker, la clase queda en *skipped* en vez de fallar.

> Por qué migrar a Postgres: H2 no se comporta igual que el motor de producción. Por ejemplo, PostgreSQL guarda microsegundos y trunca los nanosegundos. Por eso las pruebas usan como mucho milisegundos.

---

## Ejercicio C: contratos (Pact) + WireMock

### Contrato `POST /payments/authorize`
Consumidor: **checkout-service**. Proveedor: **payment-gateway**.

| Interacción | Provider state | Petición | Respuesta |
|---|---|---|---|
| Pago aprobado | `card tok_visa_4111 has sufficient funds` | amount 150.00 | `200 {authorizationId, status: "APPROVED"}` |
| Pago rechazado | `card tok_visa_0002 has insufficient funds` | amount 9000.00 | `200 {authorizationId, status: "DECLINED", reasonCode: "INSUFFICIENT_FUNDS"}` |
| Petición inválida | (ninguno) | amount -10.00 | `400 {error: "INVALID_REQUEST", message}` |

Los campos variables se describen con matchers (`stringType`, `decimalType`, regex `[A-Z]{3}`) en vez de valores fijos.

**Flujo:**
1. `PaymentGatewayConsumerPactTest` (consumidor) ejecuta el cliente real contra el mock de Pact y **genera** `target/pacts/checkout-service-payment-gateway.json`.
2. Ese archivo se publica. En este repo está copiado en `src/test/resources/pacts/`; en un equipo real se publicaría en un Pact Broker.
3. `PaymentGatewayProviderPactTest` (proveedor) levanta la app en un puerto aleatorio y **reproduce** cada interacción contra el controlador real. Solo simula `PaymentAuthorizer` en cada `@State`.

Si se cambia el contrato del lado consumidor: `mvn test -Dtest=PaymentGatewayConsumerPactTest`, y luego copiar `target/pacts/*.json` a `src/test/resources/pacts/`.

### WireMock (`PaymentGatewayClientWireMockTest`)
Cubre lo que un contrato no cubre bien:
- La forma exacta del JSON y de las cabeceras enviadas (`equalToJson`, `verify`).
- Un rechazo **no** es excepción. Los campos desconocidos se toleran. Un estado desconocido **no** se toma como aprobado.
- 400 → `InvalidPaymentRequestException`. 500/502/503/504 → `GatewayUnavailableException`.
- **Timeout** (retraso de 1.5 s contra un timeout de 500 ms), *connection reset*, respuesta vacía, *chunk* corrupto y JSON inválido.
- El cliente **no reintenta** por su cuenta (exactamente 1 llamada), para no arriesgar cobros duplicados.
