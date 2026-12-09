package com.example.payments.transaction;

import static com.example.payments.transaction.TransactionStatus.APPROVED;
import static com.example.payments.transaction.TransactionStatus.DECLINED;
import static com.example.payments.transaction.TransactionStatus.REFUNDED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import jakarta.persistence.PersistenceException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batería de pruebas compartida. Se ejecuta dos veces:
 *  - {@link TransactionRepositoryH2Test}: H2 en memoria (rápido, siempre corre).
 *  - {@link TransactionRepositoryPostgresTest}: PostgreSQL real en Testcontainers.
 * Así comprobamos que las consultas se comportan igual en el motor de producción.
 *
 * Nota: los instantes usan como mucho milisegundos porque PostgreSQL guarda microsegundos
 * y truncaría nanosegundos (H2 no), lo que haría fallar comparaciones de forma engañosa.
 */
@Transactional
abstract class AbstractTransactionRepositoryTest {

    protected static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
    protected static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    protected TransactionRepository repository;

    @Autowired
    protected TestEntityManager em;

    protected Transaction save(String merchant, String amount, TransactionStatus status, Instant createdAt) {
        return em.persistFlushFind(new Transaction(merchant, new BigDecimal(amount), "USD", status, createdAt));
    }

    protected Transaction save(String merchant, String amount, Instant createdAt) {
        return save(merchant, amount, APPROVED, createdAt);
    }

    private static List<String> amounts(List<Transaction> txs) {
        return txs.stream().map(t -> t.getAmount().toPlainString()).toList();
    }

    // ---------------------------------------------------------------------------------------------
    @Test
    @DisplayName("findInRange: [from, to) incluye el inicio y excluye el fin")
    void rangoSemiabierto() {
        save("M1", "1.00", FROM.minusMillis(1));      // justo antes → fuera
        save("M1", "2.00", FROM);                     // exactamente from → dentro
        save("M1", "3.00", TO.minusMillis(1));        // último ms → dentro
        save("M1", "4.00", TO);                       // exactamente to → fuera
        em.clear();

        List<Transaction> result = repository.findInRange(FROM, TO);

        assertThat(amounts(result)).containsExactly("2.00", "3.00");
    }

    @Test
    @DisplayName("Between (consulta derivada) es inclusivo en ambos extremos")
    void betweenEsInclusivo() {
        save("M1", "1.00", FROM.minusMillis(1));
        save("M1", "2.00", FROM);
        save("M1", "3.00", TO);                       // incluido con Between
        save("M1", "4.00", TO.plusMillis(1));
        em.clear();

        List<Transaction> result =
                repository.findByMerchantIdAndCreatedAtBetweenOrderByCreatedAtAsc("M1", FROM, TO);

        assertThat(amounts(result)).containsExactly("2.00", "3.00");
    }

    @Test
    @DisplayName("Rangos consecutivos [a,b) y [b,c) no cuentan dos veces la misma transacción")
    void rangosConsecutivosNoSeSolapan() {
        Instant mid = Instant.parse("2026-11-15T00:00:00Z");
        save("M1", "10.00", mid);
        em.clear();

        int first = repository.findInRange(FROM, mid).size();
        int second = repository.findInRange(mid, TO).size();

        assertThat(first + second).isEqualTo(1);
        assertThat(second).isEqualTo(1);
    }

    @Test
    @DisplayName("Filtra por comercio y devuelve en orden cronológico aunque se inserten desordenadas")
    void filtraPorComercioYOrdena() {
        save("M1", "30.00", Instant.parse("2026-11-20T10:00:00Z"));
        save("M2", "99.00", Instant.parse("2026-11-10T10:00:00Z"));
        save("M1", "10.00", Instant.parse("2026-11-05T10:00:00Z"));
        save("M1", "20.00", Instant.parse("2026-11-10T10:00:00Z"));
        em.clear();

        List<Transaction> result =
                repository.findByMerchantIdAndCreatedAtBetweenOrderByCreatedAtAsc("M1", FROM, TO);

        assertThat(amounts(result)).containsExactly("10.00", "20.00", "30.00");
        assertThat(result).allMatch(t -> t.getMerchantId().equals("M1"));
    }

    @Test
    @DisplayName("Rango vacío o invertido devuelve lista vacía")
    void rangoVacioOInvertido() {
        save("M1", "10.00", Instant.parse("2026-11-10T00:00:00Z"));
        em.clear();

        assertThat(repository.findInRange(FROM, FROM)).isEmpty();
        assertThat(repository.findInRange(TO, FROM)).isEmpty();
    }

    @Test
    @DisplayName("Un 'día' en hora de Ecuador (UTC-5) se traduce correctamente a UTC")
    void diaLocalEnZonaHoraria() {
        ZoneId guayaquil = ZoneId.of("America/Guayaquil");
        LocalDate day = LocalDate.of(2026, 11, 15);
        Instant start = day.atStartOfDay(guayaquil).toInstant();            // 2026-11-15T05:00Z
        Instant end = day.plusDays(1).atStartOfDay(guayaquil).toInstant();  // 2026-11-16T05:00Z

        save("M1", "1.00", Instant.parse("2026-11-15T04:59:59Z"));  // 23:59:59 del día 14 local
        save("M1", "2.00", Instant.parse("2026-11-15T05:00:00Z"));  // 00:00 del 15 local
        save("M1", "3.00", Instant.parse("2026-11-16T03:00:00Z"));  // 22:00 del 15 local (ya es 16 en UTC)
        save("M1", "4.00", Instant.parse("2026-11-16T05:00:00Z"));  // 00:00 del 16 local
        em.clear();

        assertThat(start).isEqualTo(Instant.parse("2026-11-15T05:00:00Z"));
        assertThat(amounts(repository.findInRange(start, end))).containsExactly("2.00", "3.00");
    }

    @Test
    @DisplayName("sumApprovedAmount suma solo APPROVED del comercio dentro del rango")
    void sumaSoloAprobadas() {
        save("M1", "100.25", APPROVED, Instant.parse("2026-11-02T00:00:00Z"));
        save("M1", "200.50", APPROVED, Instant.parse("2026-11-30T23:59:59Z"));
        save("M1", "999.00", DECLINED, Instant.parse("2026-11-10T00:00:00Z")); // estado distinto
        save("M1", "555.00", REFUNDED, Instant.parse("2026-11-10T00:00:00Z")); // estado distinto
        save("M2", "777.00", APPROVED, Instant.parse("2026-11-10T00:00:00Z")); // otro comercio
        save("M1", "888.00", APPROVED, TO);                                     // fuera (fin excluido)
        em.clear();

        assertThat(repository.sumApprovedAmount("M1", FROM, TO)).isEqualByComparingTo("300.75");
    }

    @Test
    @DisplayName("sumApprovedAmount devuelve 0 (no null) cuando no hay datos")
    void sumaSinDatosEsCero() {
        assertThat(repository.sumApprovedAmountOrNull("M1", FROM, TO)).isNull();
        assertThat(repository.sumApprovedAmount("M1", FROM, TO)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Paginación por estado dentro del rango")
    void paginacion() {
        for (int day = 1; day <= 5; day++) {
            save("M1", day + ".00", APPROVED, Instant.parse("2026-11-0" + day + "T12:00:00Z"));
        }
        save("M1", "9.00", DECLINED, Instant.parse("2026-11-03T12:00:00Z"));
        em.clear();

        Page<Transaction> page = repository.findByStatusAndCreatedAtBetween(
                APPROVED, FROM, TO, PageRequest.of(1, 2, Sort.by("createdAt")));

        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(page.getTotalPages()).isEqualTo(3);
        assertThat(amounts(page.getContent())).containsExactly("3.00", "4.00");
    }

    @Test
    @DisplayName("Conteo con rango semiabierto mediante consulta derivada")
    void conteo() {
        save("M1", "1.00", DECLINED, FROM);
        save("M2", "1.00", DECLINED, Instant.parse("2026-11-20T00:00:00Z"));
        save("M1", "1.00", DECLINED, TO);
        save("M1", "1.00", APPROVED, Instant.parse("2026-11-20T00:00:00Z"));

        assertThat(repository.countByStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(DECLINED, FROM, TO))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("Ida y vuelta: monto NUMERIC(12,2) e instante UTC se conservan")
    void idaYVuelta() {
        Instant at = Instant.parse("2026-11-07T15:30:45.123Z");
        Long id = save("M1", "1234.56", at).getId();
        em.clear();

        Transaction loaded = repository.findById(id).orElseThrow();

        assertThat(loaded.getAmount()).isEqualByComparingTo("1234.56");
        assertThat(loaded.getCreatedAt()).isEqualTo(at);
        assertThat(loaded.getCurrency()).isEqualTo("USD");
        assertThat(loaded.getStatus()).isEqualTo(APPROVED);
    }

    @Test
    @DisplayName("La restricción CHECK (amount > 0) de la migración se respeta")
    void checkConstraint() {
        assertThatThrownBy(() -> save("M1", "0.00", FROM))
                .isInstanceOf(PersistenceException.class);
    }
}
