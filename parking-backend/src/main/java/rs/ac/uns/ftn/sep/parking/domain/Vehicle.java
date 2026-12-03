package rs.ac.uns.ftn.sep.parking.domain;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "vehicle")
public class Vehicle {
    @Id public UUID id;
    @Column(name = "user_id", nullable = false) public UUID userId;
    @Column(name = "plate_number", nullable = false, length = 20) public String plateNumber;
    @Column(name = "created_at", nullable = false) public Instant createdAt;
    @Column(name = "updated_at", nullable = false) public Instant updatedAt;
    protected Vehicle() {}
    public Vehicle(UUID id, UUID userId, String plateNumber, Instant now) {
        this.id = id; this.userId = userId; this.plateNumber = plateNumber; this.createdAt = now; this.updatedAt = now;
    }
}
