package rs.ac.uns.ftn.sep.bank.payment;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rs.ac.uns.ftn.sep.bank.api.ApiException;

/** Validates the subset of IPS payment orders issued by this bank for parking. */
public final class IpsQr {
    private static final Pattern ORDER = Pattern.compile(
            "K:PR\\|V:01\\|C:1\\|R:([0-9]{18})\\|N:[^|\\p{Cntrl}]{1,70}"
            + "\\|I:RSD([0-9]{1,10},[0-9]{2})\\|SF:221\\|S:Parking [0-9]{24}");

    private IpsQr() {
    }

    public static String create(String account, String recipient, BigDecimal amount, String reference) {
        String payload = "K:PR|V:01|C:1|R:" + account + "|N:" + recipient
                + "|I:RSD" + amount.toPlainString().replace('.', ',') + "|SF:221|S:Parking " + reference;
        validate(payload);
        return payload;
    }

    public static void validate(String payload) {
        if (payload == null || payload.length() > 256) {
            throw invalidOrder();
        }
        Matcher order = ORDER.matcher(payload);
        if (!order.matches() || Long.parseLong(order.group(1)) % 97 != 1
                || new BigDecimal(order.group(2).replace(',', '.')).signum() <= 0) {
            throw invalidOrder();
        }
    }

    private static ApiException invalidOrder() {
        return ApiException.badRequest("Nevažeći IPS QR nalog za parking");
    }
}
