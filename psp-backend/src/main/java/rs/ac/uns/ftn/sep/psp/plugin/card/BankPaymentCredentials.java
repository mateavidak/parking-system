package rs.ac.uns.ftn.sep.psp.plugin.card;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Merchant's bank payment config (decrypted): bank MERCHANT_ID and the HMAC key shared with the bank. */
record BankPaymentCredentials(String bankMerchantId, String bankHmacKey) {

    static BankPaymentCredentials parse(String json, JsonMapper jsonMapper) {
        if (json == null || json.isBlank()) {
            throw new IllegalStateException("Bank payment config is missing");
        }
        JsonNode node = jsonMapper.readTree(json);
        String merchantId = text(node, "bankMerchantId");
        String key = text(node, "bankHmacKey");
        if (merchantId == null || key == null) {
            throw new IllegalStateException("Bank payment config must contain bankMerchantId and bankHmacKey");
        }
        return new BankPaymentCredentials(merchantId, key);
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    @Override
    public String toString() {
        return "BankPaymentCredentials[bankMerchantId=" + bankMerchantId + "]";
    }
}
