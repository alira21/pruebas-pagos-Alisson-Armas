package com.example.payments.commission;

import java.util.List;

/** Fuente de los tramos vigentes (BD, configuración, otro servicio...). Se simula con Mockito. */
public interface CommissionTierProvider {

    List<CommissionTier> activeTiers();
}
