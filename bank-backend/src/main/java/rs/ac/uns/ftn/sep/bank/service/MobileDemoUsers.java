package rs.ac.uns.ftn.sep.bank.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
@Order(100)
public class MobileDemoUsers implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public MobileDemoUsers(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String hash = new BCryptPasswordEncoder().encode("ParkingDemo2026!");
        seed("petar", "265000000000000011", hash);
        seed("ana", "265000000000000012", hash);
    }

    private void seed(String username, String account, String hash) {
        jdbc.update("""
                INSERT INTO bank_mobile_user (username, password_hash, account_id)
                SELECT ?, ?, id FROM account WHERE account_number = ? AND owner_type = 'CUSTOMER'
                ON CONFLICT DO NOTHING
                """, username, hash, account);
    }
}
