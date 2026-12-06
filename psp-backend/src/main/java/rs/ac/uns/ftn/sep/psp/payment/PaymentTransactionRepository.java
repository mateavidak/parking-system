package rs.ac.uns.ftn.sep.psp.payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.ftn.sep.psp.domain.PspTransaction;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

/** Queries of the payment flow over psp_transaction (locks, reconciliation, redirect URL). */
public interface PaymentTransactionRepository extends JpaRepository<PspTransaction, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.id = :id")
    Optional<PspTransaction> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.merchantId = :merchantId and t.merchantOrderId = :orderId")
    Optional<PspTransaction> findByMerchantOrderForUpdate(@Param("merchantId") UUID merchantId,
            @Param("orderId") UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PspTransaction t where t.paymentTokenHash = :hash")
    Optional<PspTransaction> findByPaymentTokenHashForUpdate(@Param("hash") String hash);

    Optional<PspTransaction> findByPaymentTokenHash(String paymentTokenHash);

    Optional<PspTransaction> findByMerchantIdAndMerchantOrderId(UUID merchantId, UUID merchantOrderId);

    Optional<PspTransaction> findFirstByProviderReference(String providerReference);

    /** GLOBAL_TRANSACTION_ID has no unique index, so the newest transaction of that merchant wins. */
    Optional<PspTransaction> findFirstByMerchantIdAndGlobalTransactionIdOrderByCreatedAtDesc(UUID merchantId,
            String globalTransactionId);

    Optional<PspTransaction> findByPaymentMethodCodeAndProviderReferenceAndStanAndPspTimestamp(
            String paymentMethodCode, String providerReference, String stan, Instant pspTimestamp);

    @Query("select t.id from PspTransaction t where t.status = :status and t.updatedAt < :before order by t.updatedAt")
    List<UUID> findIdsByStatusUpdatedBefore(@Param("status") PspTransactionStatus status,
            @Param("before") Instant before, Pageable pageable);

    @Query("select t.id from PspTransaction t where t.status = :status and t.expiresAt < :before order by t.expiresAt")
    List<UUID> findIdsByStatusExpiredBefore(@Param("status") PspTransactionStatus status,
            @Param("before") Instant before, Pageable pageable);

    @Query(value = "SELECT redirect_url FROM psp_transaction WHERE id = :id", nativeQuery = true)
    String findRedirectUrl(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE psp_transaction SET redirect_url = :url WHERE id = :id", nativeQuery = true)
    int updateRedirectUrl(@Param("id") UUID id, @Param("url") String url);
}
