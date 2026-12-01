package rs.ac.uns.ftn.sep.psp.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;

public interface PspUserRepository extends JpaRepository<PspUser, UUID> {

    Optional<PspUser> findByUsername(String username);

    Optional<PspUser> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    List<PspUser> findAllByMerchantId(UUID merchantId);

    Optional<PspUser> findFirstByMerchantIdAndRole(UUID merchantId, UserRole role);

    List<PspUser> findAllByMerchantIdInAndRole(Collection<UUID> merchantIds, UserRole role);

    /**
     * Atomically records the TOTP time step as used. Returns 0 when the same or a newer step was
     * already used (the code is a replay).
     */
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("""
            update PspUser u set u.mfaLastUsedStep = :step
            where u.id = :id and (u.mfaLastUsedStep is null or u.mfaLastUsedStep < :step)""")
    int markTotpStepUsed(@Param("id") UUID id, @Param("step") long step);
}
