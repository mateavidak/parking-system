package rs.ac.uns.ftn.sep.bank.repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import rs.ac.uns.ftn.sep.bank.domain.Account;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    /**
     * Reserves funds in one atomic statement. Returns 1 when the account had enough available funds
     * (balance - reserved_amount >= debit) and 0 otherwise, so concurrent payments from the same
     * account can never exceed the balance.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE account
               SET reserved_amount = reserved_amount + :debit, version = version + 1, updated_at = now()
             WHERE id = :id AND balance - reserved_amount >= :debit""", nativeQuery = true)
    int reserve(@Param("id") UUID id, @Param("debit") BigDecimal debit);
}
