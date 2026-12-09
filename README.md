<div align="center">

# Taller de Pruebas de Software

**Servicio de pagos · Diseño y Arquitectura de Software**

Pruebas unitarias · Integración con base de datos · Pruebas de contrato

`Java 17+` · `Spring Boot 3.4.1` · `JUnit 5` · `Mockito` · `PIT` · `Testcontainers` · `Pact` · `WireMock`

</div>

---

## Resumen

| | Ejercicio | Qué se hizo | Resultado |
|:-:|---|---|---|
| **A** | Unitarias + Mockito | Servicio de comisiones por tramos, pruebas de límites y redondeo, mutation testing con PIT | 55 aprobadas |
| **B** | Integración + BD | Repositorio JPA con consultas por rango de fechas, en H2 y PostgreSQL | 12 aprobadas · 12 omitidas* |
| **C** | Contratos + WireMock | Contrato Pact de `/payments/authorize` y manejo de fallos del cliente | 22 aprobadas |
| | **Total** | | **89 aprobadas · 0 fallidas · 12 omitidas** |

<sub>* Las pruebas de PostgreSQL se omiten automáticamente cuando el equipo no tiene Docker.</sub>

---

## Índice

1. [Requisitos](#1-requisitos)
2. [Cómo ejecutar](#2-cómo-ejecutar)
3. [Estructura del proyecto](#3-estructura-del-proyecto)
4. [Ejercicio A: unitarias, Mockito y PIT](#4-ejercicio-a-unitarias-mockito-y-pit)
5. [Ejercicio B: integración con base de datos](#5-ejercicio-b-integración-con-base-de-datos)
6. [Ejercicio C: contratos con Pact y WireMock](#6-ejercicio-c-contratos-con-pact-y-wiremock)
7. [Problemas comunes](#7-problemas-comunes)

---

## 1. Requisitos

| Herramienta | Versión | Necesaria para |
|---|---|---|
| JDK | 17 o superior | Todo el proyecto |
| Maven | 3.9 o superior (IntelliJ ya lo incluye) | Compilar y ejecutar |
| Docker Desktop | Reciente | Solo las pruebas con PostgreSQL |

> [!NOTE]
> Sin Docker el proyecto funciona igual. Las 12 pruebas de PostgreSQL aparecen como *omitidas*, no como fallidas.

---

## 2. Cómo ejecutar

### Con Maven

| Qué ejecutar | Comando |
|---|---|
| Todas las pruebas | `mvn test` |
| Solo el Ejercicio A | `mvn test -Dtest="Commission*,DefaultCommission*"` |
| Solo el Ejercicio B | `mvn test -Dtest="TransactionRepository*"` |
| Solo el Ejercicio C | `mvn test -Dtest="PaymentGateway*"` |
| Mutation testing (PIT) | `mvn test-compile org.pitest:pitest-maven:mutationCoverage` |

El reporte de PIT se genera en `target/pit-reports/index.html`.

### Con IntelliJ IDEA

1. **File → Open** y elegir la carpeta que contiene `pom.xml`.
2. Si aparece *"Maven build script found"*, hacer clic en **Load**.
3. Si pide JDK: **File → Project Structure → Project → SDK**.
4. Clic derecho en `src/test/java` → **Run 'All Tests'**.
5. Para PIT: panel **Maven** → **Plugins → pitest → pitest:mutationCoverage**.

---

## 3. Estructura del proyecto

```
src
├── main
│   ├── java/com/example/payments
│   │   ├── commission/       → Ejercicio A · CommissionService
│   │   ├── transaction/      → Ejercicio B · Transaction y TransactionRepository
│   │   ├── gateway/          → Ejercicio C · cliente HTTP (consumidor)
│   │   └── authorization/    → Ejercicio C · controlador (proveedor)
│   └── resources
│       ├── application.properties
│       └── db/migration/V1__create_transactions.sql
└── test
    ├── java/com/example/payments   → una carpeta de pruebas por paquete
    └── resources/pacts             → contrato Pact
```

---

## 4. Ejercicio A: unitarias, Mockito y PIT

### El servicio

`CommissionService` calcula la comisión de una transacción con **tramos planos**: busca el tramo donde cae el monto y aplica esa tasa al monto completo.

| Tramo | Monto en USD (límites incluidos) | Tasa |
|:-:|---|:-:|
| 1 | 0.01 – 1 000.00 | 2.5 % |
| 2 | 1 000.01 – 10 000.00 | 2.0 % |
| 3 | 10 000.01 en adelante | 1.5 % |

| Regla | Detalle |
|---|---|
| Redondeo | 2 decimales con `HALF_UP` |
| Comisión mínima | 0.50, evaluada después de redondear |
| Comisión máxima | 250.00, evaluada después de redondear |
| Validaciones | Se rechazan montos ≤ 0, montos con más de 2 decimales y comercio vacío |

### Las pruebas

| Tipo de caso | Ejemplo | Qué demuestra |
|---|---|---|
| Límites entre tramos | `1000.00 → 25.00` · `1000.01 → 20.00` | Cada borde se prueba de los dos lados |
| Redondeo | `100.20 → 2.51` | Con `HALF_EVEN` daría 2.50; se detecta si cambia el modo |
| Mínimo | `19.59 → 0.50` | Se aplica el mínimo |
| Justo en el mínimo | `20.00 → 0.50` | El valor exacto no activa la regla |
| Tope | `16667.00 → 250.00` | Se aplica el tope |
| Entradas inválidas | `0` · `-0.01` · `10.005` | Se rechazan antes de llamar a los colaboradores |

### Mockito

| Técnica | Para qué se usó |
|---|---|
| `when(...).thenReturn(...)` | Simular tramos normales, vacíos, nulos, con huecos o solapados |
| `verifyNoInteractions(...)` | Confirmar que una entrada inválida no consulta tramos ni audita |
| `ArgumentCaptor` | Revisar la comisión exacta que se envía a la auditoría |
| `verify(..., times(1))` | Asegurar que los tramos se consultan una sola vez |

### PIT (mutation testing)

| Parámetro | Valor |
|---|---|
| Mutadores | `STRONGER` |
| Umbral de mutantes eliminados | 90 % |
| Umbral de cobertura de líneas | 95 % |
| Resultado | BUILD SUCCESS |

> [!TIP]
> Ejemplo de mutante eliminado: PIT cambia `rawFee.compareTo(MAXIMUM_FEE) > 0` por `>= 0`. La prueba con `16666.67` lo detecta porque espera que el tope **no** se marque como aplicado.

---

## 5. Ejercicio B: integración con base de datos

### Esquema

La tabla `transactions` la crea **Flyway** con `V1__create_transactions.sql`, en SQL compatible con H2 y PostgreSQL. Incluye `CHECK (amount > 0)` y un índice por comercio y fecha. Hibernate solo valida el esquema.

### Consultas

| Método | Tipo | Rango de fechas |
|---|---|---|
| `findByMerchantIdAndCreatedAtBetween…` | Derivada | `[from, to]` — incluye ambos extremos |
| `findInRange` | `@Query` | `[from, to)` — semiabierto |
| `sumApprovedAmount` | `@Query` + `default` | `[from, to)` — devuelve 0 si no hay datos |
| `findByStatusAndCreatedAtBetween` | Derivada + `Pageable` | Paginado |

### Pruebas

Una sola batería de **12 pruebas** se ejecuta sobre dos bases de datos:

| Clase | Base de datos | Configuración |
|---|---|---|
| `TransactionRepositoryH2Test` | H2 en memoria | `@DataJpaTest` |
| `TransactionRepositoryPostgresTest` | PostgreSQL 16 en Docker | `@DataJpaTest` · Testcontainers · `@ServiceConnection` |

| Qué se verifica |
|---|
| Bordes exactos de fecha (±1 ms) |
| Rangos consecutivos sin contar dos veces la misma transacción |
| Filtro por comercio y orden cronológico |
| Rangos vacíos e invertidos |
| Un día en hora de Ecuador (UTC-5) convertido a UTC |
| Suma de transacciones aprobadas y paginación |
| Montos `NUMERIC(12,2)` y fechas sin pérdida de datos |
| Restricción `CHECK (amount > 0)` |

> [!NOTE]
> PostgreSQL guarda microsegundos y descarta nanosegundos, a diferencia de H2. Por eso las pruebas usan como máximo milisegundos.

---

## 6. Ejercicio C: contratos con Pact y WireMock

### Contrato `POST /payments/authorize`

**Consumidor:** `checkout-service` · **Proveedor:** `payment-gateway`

| Interacción | Estado del proveedor | Monto | Respuesta |
|---|---|:-:|---|
| Pago aprobado | `card tok_visa_4111 has sufficient funds` | 150.00 | `200` · `status: "APPROVED"` |
| Pago rechazado | `card tok_visa_0002 has insufficient funds` | 9 000.00 | `200` · `status: "DECLINED"` · `reasonCode: "INSUFFICIENT_FUNDS"` |
| Petición inválida | — | -10.00 | `400` · `error: "INVALID_REQUEST"` |

### Flujo de verificación

| Paso | Quién | Qué hace |
|:-:|---|---|
| 1 | `PaymentGatewayConsumerPactTest` | Ejecuta el cliente contra el mock de Pact y genera el contrato |
| 2 | `src/test/resources/pacts/` | Guarda el contrato compartido con el proveedor |
| 3 | `PaymentGatewayProviderPactTest` | Levanta la app y reproduce cada interacción contra el controlador real |

Para regenerar el contrato: `mvn test -Dtest=PaymentGatewayConsumerPactTest` y copiar `target/pacts/*.json` a `src/test/resources/pacts/`.

### WireMock

`PaymentGatewayClientWireMockTest` comprueba cómo reacciona el cliente cuando el gateway **falla**.

| Escenario | Comportamiento esperado |
|---|---|
| Pago aprobado o rechazado | Se devuelve el resultado; un rechazo no es excepción |
| Campos nuevos en la respuesta | Se ignoran |
| Estado desconocido | `GatewayUnavailableException`, nunca se asume aprobado |
| Error 400 | `InvalidPaymentRequestException` con el código del gateway |
| Errores 500 · 502 · 503 · 504 | `GatewayUnavailableException` |
| Respuesta lenta (1.5 s, timeout de 500 ms) | `GatewayUnavailableException` |
| Fallas de red o JSON corrupto | `GatewayUnavailableException` |
| Error 503 | No se reintenta automáticamente, para evitar cobros duplicados |

---

## 7. Problemas comunes

<details>
<summary><b>'java' no se reconoce como un comando</b></summary>

Java no está instalado o no está en el PATH. Instalar Temurin JDK 21 y volver a abrir la terminal.

</details>

<details>
<summary><b>The SDK is not specified for module</b></summary>

IntelliJ no sabe qué JDK usar. Ir a **File → Project Structure → Project → SDK** y elegir 17 o superior.

</details>

<details>
<summary><b>pitest-junit5-plugin not found en el pom.xml</b></summary>

Es un aviso de IntelliJ. El plugin se descarga la primera vez que se ejecuta PIT; después desaparece.

</details>

<details>
<summary><b>12 pruebas ignoradas en el Ejercicio B</b></summary>

No hay Docker disponible. Abrir Docker Desktop, esperar a que diga *Engine running* y volver a ejecutar.

</details>

---

<div align="center">

**Alisson Armas** · Diseño y Arquitectura de Software · Diciembre 2026

<sub>Se usó Claude (Anthropic) como herramienta de apoyo en parte del código.</sub>

</div>
