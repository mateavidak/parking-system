package rs.ac.uns.ftn.sep.parking.domain;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id public UUID id;
    @Column(nullable = false, unique = true, length = 255) public String email;
    @Column(name = "password_hash", nullable = false) public String passwordHash;
    @Column(name = "first_name", nullable = false, length = 100) public String firstName;
    @Column(name = "last_name", nullable = false, length = 100) public String lastName;
    @Column(nullable = false, length = 30) public String role;
    @Column(name = "notification_minutes_before", nullable = false) public int notificationMinutesBefore;
    @Column(name = "created_at", nullable = false) public Instant createdAt;
    @Column(name = "updated_at", nullable = false) public Instant updatedAt;
    protected AppUser() {}
    public AppUser(UUID id, String email, String passwordHash, String firstName, String lastName, Instant now) {
        this.id = id; this.email = email; this.passwordHash = passwordHash;
        this.firstName = firstName; this.lastName = lastName; this.role = "USER";
        this.notificationMinutesBefore = 5; this.createdAt = now; this.updatedAt = now;
    }
}
