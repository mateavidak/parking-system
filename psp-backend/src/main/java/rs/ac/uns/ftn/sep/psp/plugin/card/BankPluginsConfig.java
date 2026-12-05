package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import rs.ac.uns.ftn.sep.psp.config.RequestAuthProperties;
import rs.ac.uns.ftn.sep.psp.payment.MerchantMethodConfigs;
import rs.ac.uns.ftn.sep.psp.payment.PaymentTransactionRepository;
import rs.ac.uns.ftn.sep.psp.payment.StatusApplier;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;
import rs.ac.uns.ftn.sep.psp.service.AuditService;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class BankPluginsConfig {
    @Bean
    BankPaymentPlugin cardPaymentPlugin(BankApiClient client, StanGenerator stan, JsonMapper mapper, Clock clock) {
        return new BankPaymentPlugin("CARD", client, stan, mapper, clock);
    }

    @Bean
    BankPaymentPlugin qrPaymentPlugin(BankApiClient client, StanGenerator stan, JsonMapper mapper, Clock clock) {
        return new BankPaymentPlugin("QR", client, stan, mapper, clock);
    }

    @Bean
    BankCallbackHandler cardBankCallback(PaymentTransactionRepository transactions, MerchantMethodConfigs configs,
            StatusApplier statuses, HmacSigner signer, AuditService audit, JsonMapper mapper,
            RequestAuthProperties auth, Clock clock) {
        return new BankCallbackHandler("CARD", transactions, configs, statuses, signer, audit, mapper, auth, clock);
    }

    @Bean
    BankCallbackHandler qrBankCallback(PaymentTransactionRepository transactions, MerchantMethodConfigs configs,
            StatusApplier statuses, HmacSigner signer, AuditService audit, JsonMapper mapper,
            RequestAuthProperties auth, Clock clock) {
        return new BankCallbackHandler("QR", transactions, configs, statuses, signer, audit, mapper, auth, clock);
    }
}
