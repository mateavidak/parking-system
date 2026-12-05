package rs.ac.uns.ftn.sep.bank.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import rs.ac.uns.ftn.sep.bank.api.ApiException;

class IpsQrTest {
    private static final String REFERENCE = "123456789012345678901234";

    @Test
    void createsRsdPaymentOrder() {
        String qr = IpsQr.create("265000000000000007", "Parking sistem", new BigDecimal("117.20"), REFERENCE);
        assertThat(qr).isEqualTo("K:PR|V:01|C:1|R:265000000000000007|N:Parking sistem"
                + "|I:RSD117,20|SF:221|S:Parking " + REFERENCE);
        IpsQr.validate(qr);
    }

    @Test
    void rejectsInvalidAccountAndAmount() {
        assertThatThrownBy(() -> IpsQr.create("265000000000000001", "Parking", new BigDecimal("1.00"), REFERENCE))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> IpsQr.create("265000000000000007", "Parking", new BigDecimal("0.00"), REFERENCE))
                .isInstanceOf(ApiException.class);
    }
}
