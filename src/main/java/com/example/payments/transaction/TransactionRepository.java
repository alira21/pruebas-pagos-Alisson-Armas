package com.example.payments.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    /**
     * Consulta derivada. OJO: "Between" es INCLUSIVO en ambos extremos (>= from AND <= to).
     */
    List<Transaction> findByMerchantIdAndCreatedAtBetweenOrderByCreatedAtAsc(
            String merchantId, Instant from, Instant to);

    /**
     * Rango semiabierto [from, to): incluye el inicio y excluye el fin.
     * Es la forma correcta para reportes por día/mes, porque los rangos consecutivos no se solapan.
     */
    @Query("""
            select t from Transaction t
            where t.createdAt >= :from and t.createdAt < :to
            order by t.createdAt asc, t.id asc
            """)
    List<Transaction> findInRange(@Param("from") Instant from, @Param("to") Instant to);

    /** Paginado por estado dentro de un rango (inclusivo, consulta derivada). */
    Page<Transaction> findByStatusAndCreatedAtBetween(
            TransactionStatus status, Instant from, Instant to, Pageable pageable);

    /** Suma cruda: SQL devuelve NULL cuando no hay filas. */
    @Query("""
            select sum(t.amount) from Transaction t
            where t.merchantId = :merchantId
              and t.status = com.example.payments.transaction.TransactionStatus.APPROVED
              and t.createdAt >= :from and t.createdAt < :to
            """)
    BigDecimal sumApprovedAmountOrNull(@Param("merchantId") String merchantId,
                                       @Param("from") Instant from, @Param("to") Instant to);

    /** Total aprobado de un comercio en [from, to). Devuelve 0 (no null) si no hay filas. */
    default BigDecimal sumApprovedAmount(String merchantId, Instant from, Instant to) {
        BigDecimal sum = sumApprovedAmountOrNull(merchantId, from, to);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    long countByStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            TransactionStatus status, Instant from, Instant to);
}
