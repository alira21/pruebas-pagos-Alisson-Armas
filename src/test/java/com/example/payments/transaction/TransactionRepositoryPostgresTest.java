package com.example.payments.transaction;

import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Las mismas pruebas, ahora contra PostgreSQL 16 real dentro de un contenedor Docker.
 *
 * - replace = NONE: NO sustituir el DataSource por H2.
 * - @ServiceConnection: Spring Boot toma URL/usuario/clave del contenedor automáticamente
 *   (reemplaza al antiguo @DynamicPropertySource).
 * - disabledWithoutDocker = true: si la máquina no tiene Docker, la clase se marca como
 *   "skipped" en vez de fallar (útil en laptops sin Docker o CI limitados).
 * - El contenedor es static: se arranca una sola vez para toda la clase.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class TransactionRepositoryPostgresTest extends AbstractTransactionRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
}
