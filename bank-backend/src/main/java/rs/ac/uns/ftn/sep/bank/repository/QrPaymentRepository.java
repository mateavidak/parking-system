package rs.ac.uns.ftn.sep.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.QrPayment;

public interface QrPaymentRepository extends JpaRepository<QrPayment, UUID> {
    Optional<QrPayment> findByPaymentRequestId(UUID paymentRequestId);

    Optional<QrPayment> findByPayload(String payload);
}
