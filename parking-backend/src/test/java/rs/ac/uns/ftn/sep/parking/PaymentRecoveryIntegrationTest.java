package rs.ac.uns.ftn.sep.parking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import rs.ac.uns.ftn.sep.parking.integration.PaymentReconciliation;
import rs.ac.uns.ftn.sep.parking.integration.PspClient;
import rs.ac.uns.ftn.sep.parking.service.PaymentInitiationService;
import rs.ac.uns.ftn.sep.parking.api.OrderController;
import rs.ac.uns.ftn.sep.parking.api.QuoteController;
import org.springframework.security.oauth2.jwt.Jwt;
import java.time.Instant;
import java.util.concurrent.*;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PaymentRecoveryIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        byte[] bytes=new byte[32]; new SecureRandom().nextBytes(bytes); String secret=Base64.getEncoder().encodeToString(bytes);
        registry.add("PARKING_JWT_SECRET",()->secret);
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired PaymentInitiationService initiation;
    @Autowired PaymentReconciliation reconciliation;
    @MockitoBean PspClient psp;
    @MockitoBean QuoteController quotes;
    @Autowired OrderController orders;

    @Test void timeoutPersistsAttemptAndReconciliationRecoversTransaction() {
        UUID user=UUID.randomUUID(), vehicle=UUID.randomUUID(), merchant=UUID.randomUUID(), order=UUID.randomUUID(), transaction=UUID.randomUUID();
        jdbc.update("insert into app_user (id,email,password_hash,first_name,last_name,role,created_at,updated_at) values (?,?,?,'Test','User','USER',now(),now())",user,user+"@example.test","hash");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"RECOVERY1");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,created_at,updated_at,request_id) values (?,?,?,?,?,'INITIAL',60,120,'RSD','CREATED',now(),now(),?)",order,merchant,user,vehicle,UUID.fromString("00000000-0000-0000-0000-000000000001"),UUID.randomUUID());
        when(psp.initiate(any(),anyString(),eq(merchant),any())).thenThrow(new ResourceAccessException("timeout"));
        assertThrows(ResponseStatusException.class,()->initiation.initiate(user,order));
        assertNotNull(jdbc.queryForObject("select payment_attempted_at from parking_order where id=?",java.sql.Timestamp.class,order));
        assertNotNull(jdbc.queryForObject("select next_reconciliation_at from parking_order where id=?",java.sql.Timestamp.class,order));
        jdbc.update("update parking_order set reconciliation_lease_until=now()-interval '1 second',next_reconciliation_at=now()-interval '1 second' where id=?",order);
        when(psp.status(merchant)).thenReturn(new PspClient.StatusResponse(merchant.toString(),transaction.toString(),"CREATED",null,null,null,new BigDecimal("120.00"),"RSD",null));
        reconciliation.reconcile();
        assertEquals(transaction,jdbc.queryForObject("select psp_transaction_id from parking_order where id=?",UUID.class,order));
        assertEquals("PAYMENT_PENDING",jdbc.queryForObject("select status from parking_order where id=?",String.class,order));
        assertNull(jdbc.queryForObject("select reconciliation_lease_until from parking_order where id=?",java.sql.Timestamp.class,order));
        assertEquals(0,jdbc.queryForObject("select count(*) from parking_session where user_id=?",Integer.class,user));
    }

    @Test void parallelOrdersAreSerializedAndRequestIdIsIdempotent() throws Exception {
        UUID user=UUID.randomUUID(), vehicle=UUID.randomUUID(), zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into app_user (id,email,password_hash,first_name,last_name,role,created_at,updated_at) values (?,?,?,'Test','User','USER',now(),now())",user,user+"@example.test","hash");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"RACE123");
        when(quotes.calculate(eq(user),any(),any())).thenReturn(new QuoteController.QuoteView(new BigDecimal("120.00"),"RSD",60));
        Jwt jwt=Jwt.withTokenValue("test").header("alg","HS256").subject(user.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        UUID request=UUID.randomUUID();
        var same=new OrderController.CreateOrder(request,vehicle,zone,null,60,new BigDecimal("120.00"),"RSD");
        var other=new OrderController.CreateOrder(UUID.randomUUID(),vehicle,zone,null,60,new BigDecimal("120.00"),"RSD");
        try(var pool=Executors.newFixedThreadPool(2)) {
            var gate=new CountDownLatch(1);
            var first=pool.submit(()->{gate.await();try{return orders.create(jwt,same).getStatusCode().value();}catch(ResponseStatusException e){return e.getStatusCode().value();}});
            var second=pool.submit(()->{gate.await();try{return orders.create(jwt,other).getStatusCode().value();}catch(ResponseStatusException e){return e.getStatusCode().value();}});
            gate.countDown(); var statuses=java.util.List.of(first.get(),second.get());
            assertTrue(statuses.contains(201)); assertTrue(statuses.contains(409));
            assertEquals(1,jdbc.queryForObject("select count(*) from parking_order where vehicle_id=?",Integer.class,vehicle));
            UUID winner=jdbc.queryForObject("select request_id from parking_order where vehicle_id=?",UUID.class,vehicle);
            var winnerRequest=winner.equals(request)?same:other;
            assertEquals(200,orders.create(jwt,winnerRequest).getStatusCode().value());
            var altered=new OrderController.CreateOrder(winner,vehicle,zone,null,60,new BigDecimal("121.00"),"RSD");
            assertEquals(409,assertThrows(ResponseStatusException.class,()->orders.create(jwt,altered)).getStatusCode().value());
        }
    }

    @Test void unresolvedManualReviewBlocksAnotherPurchase() {
        UUID user=UUID.randomUUID(),vehicle=UUID.randomUUID(),zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into app_user (id,email,password_hash,first_name,last_name,role,created_at,updated_at) values (?,?,?,'Test','User','USER',now(),now())",user,user+"@example.test","hash");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"REVIEW2");
        jdbc.update("insert into parking_order (id,merchant_order_id,user_id,vehicle_id,zone_id,type,duration_minutes,amount,currency,status,manual_review_required,created_at,updated_at) values (?,?,?,?,?,'INITIAL',60,120,'RSD','PAID',true,now(),now())",UUID.randomUUID(),UUID.randomUUID(),user,vehicle,zone);
        Jwt jwt=Jwt.withTokenValue("test").header("alg","HS256").subject(user.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        var next=new OrderController.CreateOrder(UUID.randomUUID(),vehicle,zone,null,60,new BigDecimal("120"),"RSD");
        assertEquals(409,assertThrows(ResponseStatusException.class,()->orders.create(jwt,next)).getStatusCode().value());
    }

    @Test void changedPriceRequiresNewConfirmationAndDoesNotCreateOrder() {
        UUID user=UUID.randomUUID(),vehicle=UUID.randomUUID(),zone=UUID.fromString("00000000-0000-0000-0000-000000000001");
        jdbc.update("insert into app_user (id,email,password_hash,first_name,last_name,role,created_at,updated_at) values (?,?,?,'Test','User','USER',now(),now())",user,user+"@example.test","hash");
        jdbc.update("insert into vehicle (id,user_id,plate_number,created_at,updated_at) values (?,?,?,now(),now())",vehicle,user,"PRICE1");
        when(quotes.calculate(eq(user),any(),any())).thenReturn(new QuoteController.QuoteView(new BigDecimal("130.00"),"RSD",60));
        Jwt jwt=Jwt.withTokenValue("test").header("alg","HS256").subject(user.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        var request=new OrderController.CreateOrder(UUID.randomUUID(),vehicle,zone,null,60,new BigDecimal("120.00"),"RSD");
        assertEquals(409,assertThrows(ResponseStatusException.class,()->orders.create(jwt,request)).getStatusCode().value());
        assertEquals(0,jdbc.queryForObject("select count(*) from parking_order where vehicle_id=?",Integer.class,vehicle));
    }
}
