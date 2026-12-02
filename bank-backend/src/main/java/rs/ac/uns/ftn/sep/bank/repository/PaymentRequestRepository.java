package rs.ac.uns.ftn.sep.bank.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;

public interface PaymentRequestRepository extends JpaRepository<PaymentRequest, UUID> {

    Optional<PaymentRequest> findByPaymentId(String paymentId);

    Optional<PaymentRequest> findByBankMerchantIdAndStanAndPspTimestamp(UUID bankMerchantId, String stan,
            Instant pspTimestamp);

    /** Locks the request until the end of the current transaction (one attempt per form). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select pr from PaymentRequest pr where pr.paymentId = :paymentId")
    Optional<PaymentRequest> findByPaymentIdForUpdate(@Param("paymentId") String paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select pr from PaymentRequest pr where pr.id = :id")
    Optional<PaymentRequest> findByIdForUpdate(@Param("id") UUID id);

    @Query("select pr.id from PaymentRequest pr where pr.status = :status and pr.expiresAt <= :now order by pr.expiresAt")
    List<UUID> findIdsByStatusAndExpiresAtBefore(@Param("status") PaymentRequestStatus status,
            @Param("now") Instant now, Pageable pageable);
}
