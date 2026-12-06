package rs.ac.uns.ftn.sep.psp.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.ftn.sep.psp.domain.MerchantPaymentMethod;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;

public interface MerchantPaymentMethodRepository extends JpaRepository<MerchantPaymentMethod, UUID> {

    @Query("""
            select mpm from MerchantPaymentMethod mpm join fetch mpm.paymentMethod pm
            where mpm.merchantId = :merchantId and pm.code = :code""")
    Optional<MerchantPaymentMethod> findByMerchantIdAndPaymentMethodCode(@Param("merchantId") UUID merchantId,
            @Param("code") String code);

    @Query("""
            select mpm from MerchantPaymentMethod mpm join fetch mpm.paymentMethod pm
            where mpm.merchantId = :merchantId""")
    List<MerchantPaymentMethod> findAllByMerchantId(@Param("merchantId") UUID merchantId);

    /** Methods that are active for the merchant AND globally active (shown on checkout). */
    @Query("""
            select mpm from MerchantPaymentMethod mpm join fetch mpm.paymentMethod pm
            where mpm.merchantId = :merchantId and mpm.active = true and pm.active = true
            order by pm.code""")
    List<MerchantPaymentMethod> findAllActiveForMerchant(@Param("merchantId") UUID merchantId);

    /** Number of methods that are active for the merchant AND globally active. */
    @Query("""
            select count(mpm) from MerchantPaymentMethod mpm join mpm.paymentMethod pm
            where mpm.merchantId = :merchantId and mpm.active = true and pm.active = true""")
    long countActiveForMerchant(@Param("merchantId") UUID merchantId);

    /**
     * Ids of ACTIVE merchants for which the given payment method is active. Returns scalars only, so
     * the rows are re-read after locking (see AdminPaymentMethodService).
     */
    @Query("""
            select distinct mpm.merchantId from MerchantPaymentMethod mpm join mpm.paymentMethod pm,
            Merchant m where m.id = mpm.merchantId and pm.code = :code and mpm.active = true
            and m.status = :status
            order by mpm.merchantId""")
    List<UUID> findMerchantIdsWithActiveMethod(@Param("code") String code, @Param("status") MerchantStatus status);

    default List<UUID> findMerchantIdsWithActiveMethod(String code) {
        return findMerchantIdsWithActiveMethod(code, MerchantStatus.ACTIVE);
    }

    /** Locks all subscriptions of the merchant until the end of the current transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select mpm from MerchantPaymentMethod mpm where mpm.merchantId = :merchantId")
    List<MerchantPaymentMethod> findAllByMerchantIdForUpdate(@Param("merchantId") UUID merchantId);
}
