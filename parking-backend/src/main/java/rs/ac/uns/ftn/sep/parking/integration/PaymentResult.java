package rs.ac.uns.ftn.sep.parking.integration;

import java.math.BigDecimal;

public record PaymentResult(String merchantOrderId, String pspTransactionId, String status,
        String paymentMethod, String globalTransactionId, BigDecimal amount, String currency) {}
