package rs.ac.uns.ftn.sep.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.Card;

public interface CardRepository extends JpaRepository<Card, UUID> {

    /** Lookup by hex(HMAC-SHA256(pan-hmac-key, PAN)); the PAN itself is never queried. */
    Optional<Card> findByPanHmac(String panHmac);
}
