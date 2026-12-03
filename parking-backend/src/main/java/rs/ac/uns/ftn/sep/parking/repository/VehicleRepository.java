package rs.ac.uns.ftn.sep.parking.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import rs.ac.uns.ftn.sep.parking.domain.Vehicle;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {
    List<Vehicle> findAllByUserIdOrderByCreatedAtAsc(UUID userId);
    Optional<Vehicle> findByIdAndUserId(UUID id, UUID userId);
    boolean existsByUserIdAndPlateNumber(UUID userId, String plateNumber);
}
