package rs.ac.uns.ftn.sep.bank.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** PSP addresses used by the bank ({@code app.psp}). */
@ConfigurationProperties("app.psp")
public record PspProperties(String backendUrl, String callbackPath, String bankReturnPath) {

    public String qrCallbackUrl() {
        return stripSlash(backendUrl) + "/api/v1/plugin-callbacks/QR";
    }

    public String callbackUrl() {
        return stripSlash(backendUrl) + callbackPath;
    }

    public String bankReturnUrl() {
        return stripSlash(backendUrl) + bankReturnPath;
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
