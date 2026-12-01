package rs.ac.uns.ftn.sep.psp.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import rs.ac.uns.ftn.sep.psp.domain.PaymentMethod;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, UUID> {

    Optional<PaymentMethod> findByCode(String code);

    boolean existsByCode(String code);

    List<PaymentMethod> findAllByActiveTrue();

    List<PaymentMethod> findAllByOrderByCodeAsc();

    List<PaymentMethod> findAllByActiveTrueOrderByCodeAsc();
}
