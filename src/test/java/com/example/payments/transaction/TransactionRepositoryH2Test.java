package com.example.payments.transaction;

import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

/**
 * @DataJpaTest levanta solo la capa JPA (entidades, repositorios, Flyway) sobre una BD H2
 * embebida, y envuelve cada prueba en una transacción que se revierte al final.
 */
@DataJpaTest
class TransactionRepositoryH2Test extends AbstractTransactionRepositoryTest {
}
