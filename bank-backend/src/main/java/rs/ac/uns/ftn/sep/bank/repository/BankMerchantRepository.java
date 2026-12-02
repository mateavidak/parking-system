package rs.ac.uns.ftn.sep.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;

public interface BankMerchantRepository extends JpaRepository<BankMerchant, UUID> {

    Optional<BankMerchant> findByMerchantId(String merchantId);
}
