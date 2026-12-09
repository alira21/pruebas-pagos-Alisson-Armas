package com.example.payments.commission;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LoggingCommissionAuditLog implements CommissionAuditLog {

    private static final Logger log = LoggerFactory.getLogger(LoggingCommissionAuditLog.class);

    @Override
    public void record(String merchantId, Commission commission) {
        log.info("commission merchant={} amount={} rate={} fee={}",
                merchantId, commission.amount(), commission.rate(), commission.fee());
    }
}
