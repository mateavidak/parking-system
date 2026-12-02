package rs.ac.uns.ftn.sep.psp.plugin.card;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Merchant's CARD config (decrypted): bank MERCHANT_ID and the HMAC key shared with the bank. */
record BankCardConfig(String bankMerchantId, String bankHmacKey) {

    static BankCardConfig parse(String json, JsonMapper jsonMapper) {
        if (json == null || json.isBlank()) {
            throw new IllegalStateException("CARD config is missing");
        }
        JsonNode node = jsonMapper.readTree(json);
        String merchantId = text(node, "bankMerchantId");
        String key = text(node, "bankHmacKey");
        if (merchantId == null || key == null) {
            throw new IllegalStateException("CARD config must contain bankMerchantId and bankHmacKey");
        }
        return new BankCardConfig(merchantId, key);
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    @Override
    public String toString() {
        return "BankCardConfig[bankMerchantId=" + bankMerchantId + "]";
    }
}
