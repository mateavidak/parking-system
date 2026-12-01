package rs.ac.uns.ftn.sep.psp.domain;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** A nonce already used by a merchant API request (replay protection, Z3). */
@Entity
@Table(name = "request_nonce")
@IdClass(RequestNonce.Key.class)
public class RequestNonce {

    @Id
    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Id
    @Column(nullable = false, length = 100)
    private String nonce;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RequestNonce() {
    }

    public UUID getMerchantId() { return merchantId; }
    public String getNonce() { return nonce; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }

    /** Composite primary key (merchant_id, nonce). */
    public static class Key implements Serializable {
        private UUID merchantId;
        private String nonce;

        public Key() {
        }

        public Key(UUID merchantId, String nonce) {
            this.merchantId = merchantId;
            this.nonce = nonce;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other && Objects.equals(merchantId, other.merchantId)
                    && Objects.equals(nonce, other.nonce);
        }

        @Override
        public int hashCode() {
            return Objects.hash(merchantId, nonce);
        }
    }
}
