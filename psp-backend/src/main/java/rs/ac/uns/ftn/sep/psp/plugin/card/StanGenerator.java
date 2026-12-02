package rs.ac.uns.ftn.sep.psp.plugin.card;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** STAN for the bank: nextval('stan_seq') as 6 digits with leading zeros. */
@Component
class StanGenerator {

    private final JdbcTemplate jdbcTemplate;

    StanGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    String next() {
        Long value = jdbcTemplate.queryForObject("SELECT nextval('stan_seq')", Long.class);
        return String.format("%06d", value);
    }
}
