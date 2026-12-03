package rs.ac.uns.ftn.sep.parking.api;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.domain.Vehicle;
import rs.ac.uns.ftn.sep.parking.repository.VehicleRepository;

@RestController
@RequestMapping("/api/v1/vehicles")
public class VehicleController {
    private final VehicleRepository vehicles;
    public VehicleController(VehicleRepository vehicles) { this.vehicles = vehicles; }
    public record AddVehicle(@NotBlank @Size(max = 20) String plateNumber) {}
    public record VehicleView(UUID id, String plateNumber) {}
    @GetMapping
    public List<VehicleView> list(@AuthenticationPrincipal Jwt jwt) {
        return vehicles.findAllByUserIdOrderByCreatedAtAsc(UUID.fromString(jwt.getSubject())).stream().map(VehicleController::view).toList();
    }
    @PostMapping
    public ResponseEntity<VehicleView> add(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddVehicle input) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String plate = input.plateNumber().trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (!plate.matches("[\\p{L}\\p{N}]+(?:[ -][\\p{L}\\p{N}]+)*"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Neispravna registarska oznaka");
        if (vehicles.existsByUserIdAndPlateNumber(userId, plate))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vozilo sa ovom oznakom već postoji");
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(view(vehicles.saveAndFlush(new Vehicle(UUID.randomUUID(), userId, plate, Instant.now()))));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vozilo sa ovom oznakom već postoji");
        }
    }
    private static VehicleView view(Vehicle vehicle) { return new VehicleView(vehicle.id, vehicle.plateNumber); }
}
