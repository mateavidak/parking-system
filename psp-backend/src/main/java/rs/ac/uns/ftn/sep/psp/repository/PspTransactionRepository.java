package rs.ac.uns.ftn.sep.psp.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

public interface PspTransactionRepository extends JpaRepository<PspTransaction, UUID> {

    Optional<PspTransaction> findByPaymentTokenHash(String paymentTokenHash);

    Optional<PspTransaction> findByMerchantIdAndMerchantOrderId(UUID merchantId, UUID merchantOrderId);

    Optional<PspTransaction> findByStanAndPspTimestamp(String stan, Instant pspTimestamp);

    Optional<PspTransaction> findByProviderReference(String providerReference);

    Page<PspTransaction> findAllByMerchantId(UUID merchantId, Pageable pageable);

    Page<PspTransaction> findAllByMerchantIdAndStatus(UUID merchantId, PspTransactionStatus status,
            Pageable pageable);
}
