package com.example.payments.commission;

/** Registro de auditoría de cada comisión calculada. Se simula con Mockito para verificar interacciones. */
public interface CommissionAuditLog {

    void record(String merchantId, Commission commission);
}
