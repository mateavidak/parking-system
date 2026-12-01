package rs.ac.uns.ftn.sep.psp.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import rs.ac.uns.ftn.sep.psp.domain.RequestNonce;

public interface RequestNonceRepository extends JpaRepository<RequestNonce, RequestNonce.Key> {

    /**
     * Atomically stores a nonce. Returns 1 when the nonce is new and 0 when it was already used
     * (replayed request).
     */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO request_nonce (merchant_id, nonce, expires_at, created_at)
            VALUES (:merchantId, :nonce, :expiresAt, now())
            ON CONFLICT (merchant_id, nonce) DO NOTHING""", nativeQuery = true)
    int insertIfAbsent(@Param("merchantId") UUID merchantId, @Param("nonce") String nonce,
            @Param("expiresAt") Instant expiresAt);

    @Modifying
    @Transactional
    @Query("delete from RequestNonce n where n.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
