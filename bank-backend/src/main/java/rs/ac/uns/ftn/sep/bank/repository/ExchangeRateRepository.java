package rs.ac.uns.ftn.sep.bank.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.bank.domain.ExchangeRate;

public interface ExchangeRateRepository extends JpaRepository<ExchangeRate, UUID> {

    Optional<ExchangeRate> findByCurrency(String currency);

    boolean existsByCurrency(String currency);
}
