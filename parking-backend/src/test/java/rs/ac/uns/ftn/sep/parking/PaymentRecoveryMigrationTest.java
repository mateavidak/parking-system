package rs.ac.uns.ftn.sep.parking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class PaymentRecoveryMigrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16"));

    @Test
    void migratesFreshDatabase() throws Exception {
        migrate("fresh", null);
        try (var connection = postgres.createConnection("")) {
            var query = connection.prepareStatement("select count(*) from information_schema.columns where table_schema = ? and table_name = 'parking_order' and column_name in ('request_id','payment_attempted_at','next_reconciliation_at','reconciliation_lease_until','manual_review_required')");
            query.setString(1, "fresh");
            try (var result = query.executeQuery()) {
                result.next();
                assertEquals(5, result.getInt(1));
            }
        }
    }

    @Test
    void upgradesExistingDataAndEnforcesRequestUniquenessPerUser() throws Exception {
        migrate("existing", "1.1");
        UUID user = UUID.randomUUID();
        UUID vehicle = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement()) {
            statement.execute("set search_path to existing");
            statement.execute("insert into app_user values ('" + user + "','test@example.test','hash','Test','User','USER',5,now(),now())");
            statement.execute("insert into vehicle values ('" + vehicle + "','" + user + "','TEST123',now(),now())");
            statement.execute("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,created_at,updated_at) values ('" + order + "','" + UUID.randomUUID() + "','" + user + "','" + vehicle + "','00000000-0000-0000-0000-000000000001','INITIAL',60,120,'RSD','CREATED',now(),now())");
        }
        migrate("existing", null);
        try (var connection = postgres.createConnection(""); var statement = connection.createStatement()) {
            statement.execute("set search_path to existing");
            try (var result = statement.executeQuery("select manual_review_required from parking_order where id = '" + order + "'")) {
                result.next();
                assertFalse(result.getBoolean(1));
            }
            UUID request = UUID.randomUUID();
            statement.execute("update parking_order set request_id = '" + request + "' where id = '" + order + "'");
            assertThrows(SQLException.class, () -> statement.execute("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,created_at,updated_at,request_id) values ('" + UUID.randomUUID() + "','" + UUID.randomUUID() + "','" + user + "','" + vehicle + "','00000000-0000-0000-0000-000000000001','INITIAL',60,120,'RSD','CREATED',now(),now(),'" + request + "')"));
        }
    }

    private static void migrate(String schema, String target) {
        var configuration = Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema).defaultSchema(schema).locations("classpath:db/migration");
        if (target != null) configuration.target(target);
        configuration.load().migrate();
    }
}
