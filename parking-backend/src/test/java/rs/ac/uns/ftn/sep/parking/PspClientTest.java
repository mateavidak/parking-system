package rs.ac.uns.ftn.sep.parking;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import rs.ac.uns.ftn.sep.parking.integration.PspClient;
import tools.jackson.databind.json.JsonMapper;

class PspClientTest {
    @Test void signsExactInitiationBodyAndEmptyStatusBody() throws Exception {
        byte[] random=new byte[32]; new SecureRandom().nextBytes(random); String secret=Base64.getEncoder().encodeToString(random);
        RestClient.Builder builder=RestClient.builder(); MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();
        PspClient client=new PspClient(builder,JsonMapper.builder().build(),"https://localhost:8444","MERCHANT","api-key",secret);
        UUID order=UUID.randomUUID(), transaction=UUID.randomUUID();
        server.expect(requestTo("https://localhost:8444/api/v1/payments"))
            .andExpect(method(org.springframework.http.HttpMethod.POST)).andExpect(request -> {
                var mock=(MockClientHttpRequest)request; String time=request.getHeaders().getFirst("X-Timestamp"),nonce=request.getHeaders().getFirst("X-Nonce");
                assertNotNull(time); assertNotNull(UUID.fromString(nonce));
                assertEquals(sign(secret,time+"."+nonce+"."+mock.getBodyAsString()),request.getHeaders().getFirst("X-Signature"));
                assertEquals("MERCHANT",request.getHeaders().getFirst("X-Merchant-Id"));
            }).andRespond(withSuccess("{\"pspTransactionId\":\""+transaction+"\",\"paymentUrl\":\"https://localhost:4202/pay/token\",\"expiresAt\":\"2026-12-02T12:00:00Z\"}",MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://localhost:8444/api/v1/payments/"+order+"/status"))
            .andExpect(request -> { String time=request.getHeaders().getFirst("X-Timestamp"),nonce=request.getHeaders().getFirst("X-Nonce"); assertEquals(sign(secret,time+"."+nonce+"."),request.getHeaders().getFirst("X-Signature")); })
            .andRespond(withSuccess("{\"merchantOrderId\":\""+order+"\",\"pspTransactionId\":\""+transaction+"\",\"status\":\"CREATED\",\"amount\":120.00,\"currency\":\"RSD\"}",MediaType.APPLICATION_JSON));
        client.initiate(new BigDecimal("120.00"),"RSD",order,Instant.parse("2026-12-01T10:00:00Z"));
        assertEquals("CREATED",client.status(order).status()); server.verify();
    }
    private static String sign(String secret,String message) {
        try { var mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256")); return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
}
