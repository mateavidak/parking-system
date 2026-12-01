package rs.ac.uns.ftn.sep.psp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dashboard settings: merchant code format and paging. */
@ConfigurationProperties("app.dashboard")
public record DashboardProperties(
        String merchantCodePrefix,
        int merchantCodeLength,
        String merchantCodeAlphabet,
        int defaultPageSize,
        int maxPageSize) {
}
