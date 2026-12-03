package rs.ac.uns.ftn.sep.parking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import rs.ac.uns.ftn.sep.parking.api.QuoteController;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import rs.ac.uns.ftn.sep.parking.integration.PaymentResult;
import rs.ac.uns.ftn.sep.parking.service.PaymentResultService;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuthVehicleIntegrationTest {
    private static final String TEST_KEY;
    static { byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes); TEST_KEY = Base64.getEncoder().encodeToString(bytes); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) { registry.add("PARKING_JWT_SECRET", () -> TEST_KEY); registry.add("PARKING_PSP_SHARED_SECRET", () -> TEST_KEY); registry.add("PARKING_PSP_MERCHANT_ID", () -> "test-merchant"); registry.add("PARKING_PSP_API_KEY", () -> TEST_KEY); }
    @Autowired MockMvc mvc;
    @Autowired SecretKey parkingJwtKey;
    @Autowired JdbcTemplate jdbc;
    @Autowired QuoteController quotes;
    @Autowired PaymentResultService paymentResults;

    @Test void registrationLoginAndVehicleIsolation() throws Exception {
        String firstEmail = UUID.randomUUID() + "@example.test";
        String secondEmail = UUID.randomUUID() + "@example.test";
        register(firstEmail, 201);
        register(firstEmail.toUpperCase(), 409);
        register(secondEmail, 201);
        String first = login(firstEmail);
        String second = login(secondEmail);
        mvc.perform(post("/api/v1/vehicles").header("Authorization", "Bearer " + first).contentType(MediaType.APPLICATION_JSON)
            .content("{\"plateNumber\":\"ns 123-ab\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.plateNumber").value("NS 123-AB"));
        mvc.perform(post("/api/v1/vehicles").header("Authorization", "Bearer " + first).contentType(MediaType.APPLICATION_JSON)
            .content("{\"plateNumber\":\"NS 123-AB\"}")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/vehicles").header("Authorization", "Bearer " + first).contentType(MediaType.APPLICATION_JSON)
            .content("{\"plateNumber\":\"<script>\"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + second))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + first))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].plateNumber").value("NS 123-AB"));
        mvc.perform(get("/api/v1/zones").header("Authorization", "Bearer " + first))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("ZONA_0"))
            .andExpect(jsonPath("$[0].rule.billingUnitMinutes").value(60))
            .andExpect(jsonPath("$[0].tariffs[0].pricePerHour").value(120));
        mvc.perform(get("/api/v1/zones/00000000-0000-0000-0000-000000000001/locations")
            .header("Authorization", "Bearer " + first)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].name").value("Lokacija ekstra zone"));
    }

    @Test void rejectsInvalidCredentialsAndTokens() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"not-an-email\",\"password\":\"short\"}"))
            .andExpect(status().isBadRequest());
        String email = UUID.randomUUID() + "@example.test";
        register(email, 201);
        String valid = login(email);
        String[] parts = valid.split("\\.");
        char first = parts[2].charAt(0);
        String modified = parts[0] + "." + parts[1] + "." + (first == 'A' ? 'B' : 'A') + parts[2].substring(1);
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + modified)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"incorrect-password\"}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/vehicles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer broken.token.value"))
            .andExpect(status().isUnauthorized());
        var claims = JwtClaimsSet.builder().issuer("parking-backend").subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now().minusSeconds(7200)).expiresAt(Instant.now().minusSeconds(3600)).build();
        var encoder = NimbusJwtEncoder.withSecretKey(parkingJwtKey).algorithm(MacAlgorithm.HS256).build();
        String expired = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + expired)).andExpect(status().isUnauthorized());
    }

    @Test void calculatesPriceAndEnforcesOwnershipAndTimeRules() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        register(email, 201);
        UUID user = jdbc.queryForObject("select id from app_user where email=?", UUID.class, email);
        UUID vehicle = UUID.randomUUID();
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())", vehicle, user, "NS123");
        UUID zone = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var request = new QuoteController.QuoteRequest(vehicle, zone, null, 120);
        var quote = quotes.calculate(user, request, Instant.parse("2026-12-01T09:00:00Z"));
        assertEquals(0, new BigDecimal("180.00").compareTo(quote.amount()));
        assertEquals("RSD", quote.currency());
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(UUID.randomUUID(), request, Instant.parse("2026-12-01T09:00:00Z")));
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(user, new QuoteController.QuoteRequest(vehicle, zone, null, 90), Instant.parse("2026-12-01T09:00:00Z")));
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(user, request, Instant.parse("2026-12-01T19:30:00Z")));
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(user, request, Instant.parse("2026-12-06T09:00:00Z")));
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(user, request, Instant.parse("2026-12-01T05:59:59Z")));
        assertDoesNotThrow(() -> quotes.calculate(user, request, Instant.parse("2026-12-01T06:00:00Z")));
        assertDoesNotThrow(() -> quotes.calculate(user, request, Instant.parse("2026-12-01T18:00:00Z")));
        assertThrows(ResponseStatusException.class, () -> quotes.calculate(user, new QuoteController.QuoteRequest(vehicle, zone, null, 180), Instant.parse("2026-12-01T09:00:00Z")));
    }

    @Test void anotherUserCannotSeeOrdersSessionsOrPurchaseForForeignVehicle() throws Exception {
        String emailA=UUID.randomUUID()+"@example.test",emailB=UUID.randomUUID()+"@example.test";
        register(emailA,201); register(emailB,201);
        String tokenB=login(emailB);
        UUID userA=jdbc.queryForObject("select id from app_user where email=?",UUID.class,emailA);
        UUID vehicle=UUID.randomUUID(),order=UUID.randomUUID(),merchant=UUID.randomUUID(),session=UUID.randomUUID();
        UUID zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,userA,"PRIVATE1");
        jdbc.update("insert into parking_session (id,user_id,vehicle_id,plate_number,zone_id,start_time,end_time,status,created_at,updated_at) values (?,?,?,'PRIVATE1',?,now(),now()+interval '1 hour','ACTIVE',now(),now())",session,userA,vehicle,zone);
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,session_id,type,duration_minutes,amount,currency,status,created_at,updated_at) values (?,?,?,?,?,?,'INITIAL',60,120,'RSD','PAID',now(),now())",order,merchant,userA,vehicle,zone,session);
        mvc.perform(get("/api/v1/parking/orders/"+order).header("Authorization","Bearer "+tokenB)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/parking/orders/by-merchant/"+merchant).header("Authorization","Bearer "+tokenB)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/parking/sessions/active").header("Authorization","Bearer "+tokenB)).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/v1/parking/history").header("Authorization","Bearer "+tokenB)).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(post("/api/v1/parking/quotes").header("Authorization","Bearer "+tokenB).contentType(MediaType.APPLICATION_JSON)
            .content("{\"vehicleId\":\""+vehicle+"\",\"zoneId\":\""+zone+"\",\"durationMinutes\":60}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/parking/orders/"+order+"/payment").header("Authorization","Bearer "+tokenB)).andExpect(status().isConflict());
    }

    @Test void expiredSessionIsNotReturnedAsActive() throws Exception {
        String email=UUID.randomUUID()+"@example.test"; register(email,201); String token=login(email);
        UUID user=jdbc.queryForObject("select id from app_user where email=?",UUID.class,email),vehicle=UUID.randomUUID(),session=UUID.randomUUID();
        UUID zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"EXPIRED1");
        jdbc.update("insert into parking_session (id,user_id,vehicle_id,plate_number,zone_id,start_time,end_time,status,created_at,updated_at) values (?,?,?,'EXPIRED1',?,now()-interval '2 hours',now()-interval '1 hour','ACTIVE',now(),now())",session,user,vehicle,zone);
        mvc.perform(get("/api/v1/parking/sessions/active").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(content().json("[]"));
        assertEquals("EXPIRED",jdbc.queryForObject("select status from parking_session where id=?",String.class,session));
    }

    @Test void successIsIdempotentAndFailureDoesNotActivate() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        register(email, 201);
        UUID user = jdbc.queryForObject("select id from app_user where email=?", UUID.class, email);
        UUID vehicle = UUID.randomUUID(), merchant = UUID.randomUUID(), transaction = UUID.randomUUID(), order = UUID.randomUUID();
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())", vehicle,user,"BG123");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())", order,merchant,user,vehicle,UUID.fromString("00000000-0000-0000-0000-000000000001"),transaction);
        PaymentResult success = new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD","global",new BigDecimal("120.00"),"RSD");
        paymentResults.apply(success,false);
        paymentResults.apply(success,false);
        assertEquals(1, jdbc.queryForObject("select count(*) from parking_session where vehicle_id=?",Integer.class,vehicle));
        assertEquals(1, jdbc.queryForObject("select count(*) from notification where user_id=?",Integer.class,user));
        paymentResults.apply(new PaymentResult(merchant.toString(),transaction.toString(),"FAILED","CARD",null,new BigDecimal("120.00"),"RSD"),false);
        assertEquals("PAID",jdbc.queryForObject("select status from parking_order where id=?",String.class,order));
        UUID failedMerchant=UUID.randomUUID(), failedTransaction=UUID.randomUUID(), failedOrder=UUID.randomUUID();
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())", failedOrder,failedMerchant,user,vehicle,UUID.fromString("00000000-0000-0000-0000-000000000001"),failedTransaction);
        paymentResults.apply(new PaymentResult(failedMerchant.toString(),failedTransaction.toString(),"FAILED","CARD",null,new BigDecimal("120.00"),"RSD"),false);
        assertEquals("FAILED",jdbc.queryForObject("select status from parking_order where id=?",String.class,failedOrder));
        paymentResults.apply(new PaymentResult(failedMerchant.toString(),failedTransaction.toString(),"EXPIRED","CARD",null,new BigDecimal("120.00"),"RSD"),false);
        assertEquals("FAILED",jdbc.queryForObject("select status from parking_order where id=?",String.class,failedOrder));
        assertThrows(ResponseStatusException.class,()->paymentResults.apply(new PaymentResult(merchant.toString(),UUID.randomUUID().toString(),"SUCCESS","CARD",null,new BigDecimal("120.00"),"RSD"),false));
        assertThrows(ResponseStatusException.class,()->paymentResults.apply(new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD",null,new BigDecimal("121.00"),"RSD"),false));
        assertThrows(ResponseStatusException.class,()->paymentResults.apply(new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD",null,new BigDecimal("120.00"),"EUR"),false));
        assertEquals(1,jdbc.queryForObject("select count(*) from parking_session where vehicle_id=?",Integer.class,vehicle));
    }

    @Test void webhookAuthenticatesRawBodyAndRejectsTampering() throws Exception {
        String email=UUID.randomUUID()+"@example.test"; register(email,201);
        UUID user=jdbc.queryForObject("select id from app_user where email=?",UUID.class,email);
        UUID vehicle=UUID.randomUUID(),merchant=UUID.randomUUID(),transaction=UUID.randomUUID(),order=UUID.randomUUID();
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"NS999");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())",order,merchant,user,vehicle,UUID.fromString("00000000-0000-0000-0000-000000000001"),transaction);
        String event=UUID.randomUUID().toString(), timestamp=Long.toString(Instant.now().getEpochSecond());
        String body="{\"eventId\":\""+event+"\",\"merchantOrderId\":\""+merchant+"\",\"pspTransactionId\":\""+transaction+"\",\"status\":\"SUCCESS\",\"paymentMethod\":\"CARD\",\"amount\":120.00,\"currency\":\"RSD\"}";
        var mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(TEST_KEY.getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA256"));
        String signature=java.util.HexFormat.of().formatHex(mac.doFinal((timestamp+"."+body).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        String old=Long.toString(Instant.now().minusSeconds(600).getEpochSecond());
        String oldSignature=java.util.HexFormat.of().formatHex(mac.doFinal((old+"."+body).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        mvc.perform(post("/api/v1/payments/notifications").header("X-Event-Id",event).header("X-Timestamp",old).header("X-Signature",oldSignature)
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/payments/notifications").header("X-Event-Id",UUID.randomUUID().toString()).header("X-Timestamp",timestamp).header("X-Signature",signature)
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/payments/notifications").header("X-Event-Id",event).header("X-Timestamp",timestamp).header("X-Signature",signature)
            .contentType(MediaType.APPLICATION_JSON).content(body.replace("120.00","121.00"))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/payments/notifications").header("X-Event-Id",event).header("X-Timestamp",timestamp).header("X-Signature",signature)
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        assertEquals("PAID",jdbc.queryForObject("select status from parking_order where id=?",String.class,order));
    }

    @Test void concurrentSuccessCreatesOneSession() throws Exception {
        String email=UUID.randomUUID()+"@example.test"; register(email,201);
        UUID user=jdbc.queryForObject("select id from app_user where email=?",UUID.class,email);
        UUID vehicle=UUID.randomUUID(),merchant=UUID.randomUUID(),transaction=UUID.randomUUID(),order=UUID.randomUUID();
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"BG456");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())",order,merchant,user,vehicle,UUID.fromString("00000000-0000-0000-0000-000000000001"),transaction);
        var result=new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD","global",new BigDecimal("120"),"RSD");
        try (var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var gate=new java.util.concurrent.CountDownLatch(1);
            var one=pool.submit(() -> { gate.await(); paymentResults.apply(result,false); return null; });
            var two=pool.submit(() -> { gate.await(); paymentResults.apply(result,false); return null; });
            gate.countDown(); one.get(); two.get();
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from parking_session where vehicle_id=?",Integer.class,vehicle));
        assertEquals(1,jdbc.queryForObject("select count(*) from notification where user_id=?",Integer.class,user));
    }

    @Test void successfulPaymentWithExistingSessionRequiresReview() throws Exception {
        String email=UUID.randomUUID()+"@example.test"; register(email,201);
        UUID user=jdbc.queryForObject("select id from app_user where email=?",UUID.class,email);
        UUID vehicle=UUID.randomUUID(), merchant=UUID.randomUUID(), transaction=UUID.randomUUID(), order=UUID.randomUUID(), zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"REVIEW1");
        jdbc.update("insert into parking_session (id,user_id,vehicle_id,plate_number,zone_id,start_time,end_time,status,created_at,updated_at) values (?,?,?,'REVIEW1',?,now(),now()+interval '1 hour','ACTIVE',now(),now())",UUID.randomUUID(),user,vehicle,zone);
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())",order,merchant,user,vehicle,zone,transaction);
        paymentResults.apply(new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD","global",new BigDecimal("120"),"RSD"),false);
        assertEquals("PAID",jdbc.queryForObject("select status from parking_order where id=?",String.class,order));
        assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("select manual_review_required from parking_order where id=?",Boolean.class,order)));
        assertNull(jdbc.queryForObject("select session_id from parking_order where id=?",UUID.class,order));
        assertEquals(1,jdbc.queryForObject("select count(*) from parking_session where vehicle_id=?",Integer.class,vehicle));
    }

    @Test void activationRollsBackWhenNotificationInsertFails() throws Exception {
        String email=UUID.randomUUID()+"@example.test"; register(email,201);
        UUID user=jdbc.queryForObject("select id from app_user where email=?",UUID.class,email);
        UUID vehicle=UUID.randomUUID(), merchant=UUID.randomUUID(), transaction=UUID.randomUUID(), order=UUID.randomUUID(), zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"ROLLBACK1");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,psp_transaction_id,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAYMENT_PENDING',?,now(),now())",order,merchant,user,vehicle,zone,transaction);
        jdbc.execute("create function test_fail_notification() returns trigger language plpgsql as $$ begin raise exception 'test failure'; end $$");
        jdbc.execute("create trigger test_fail_notification before insert on notification for each row execute function test_fail_notification()");
        try {
            assertThrows(RuntimeException.class,()->paymentResults.apply(new PaymentResult(merchant.toString(),transaction.toString(),"SUCCESS","CARD","global",new BigDecimal("120"),"RSD"),false));
            assertEquals("PAYMENT_PENDING",jdbc.queryForObject("select status from parking_order where id=?",String.class,order));
            assertEquals(0,jdbc.queryForObject("select count(*) from parking_session where vehicle_id=?",Integer.class,vehicle));
        } finally {
            jdbc.execute("drop trigger test_fail_notification on notification");
            jdbc.execute("drop function test_fail_notification()");
        }
    }

    private void register(String email, int expected) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"firstName\":\"Ana\",\"lastName\":\"Test\",\"email\":\"" + email + "\",\"password\":\"valid-password-123\"}"))
            .andExpect(status().is(expected)).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("passwordHash"))));
    }
    private String login(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"valid-password-123\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var matcher = Pattern.compile("\\\"token\\\":\\\"([^\\\"]+)\\\"").matcher(body);
        if (!matcher.find()) throw new AssertionError("Missing token");
        return matcher.group(1);
    }
}
