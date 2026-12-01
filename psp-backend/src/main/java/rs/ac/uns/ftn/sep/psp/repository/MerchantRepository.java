package rs.ac.uns.ftn.sep.psp.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import rs.ac.uns.ftn.sep.psp.domain.Merchant;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {

    Optional<Merchant> findByMerchantCode(String merchantCode);

    Optional<Merchant> findByName(String name);

    boolean existsByMerchantCode(String merchantCode);

    boolean existsByNameIgnoreCase(String name);

    /** Locks the merchant row until the end of the current transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Merchant m where m.id = :id")
    Optional<Merchant> findByIdForUpdate(@Param("id") UUID id);
}
