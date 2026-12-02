package rs.ac.uns.ftn.sep.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.BankTransaction;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {

    Optional<BankTransaction> findByPaymentRequestId(UUID paymentRequestId);
}
