package rs.ac.uns.ftn.sep.bank.web;

import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

import rs.ac.uns.ftn.sep.bank.config.CardFormProperties;
import rs.ac.uns.ftn.sep.bank.config.PspProperties;
import rs.ac.uns.ftn.sep.bank.domain.BankMerchant;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.payment.CardForm;
import rs.ac.uns.ftn.sep.bank.payment.CardPaymentService;
import rs.ac.uns.ftn.sep.bank.payment.PaymentFormResult;
import rs.ac.uns.ftn.sep.bank.repository.BankMerchantRepository;
import rs.ac.uns.ftn.sep.bank.repository.PaymentRequestRepository;
import rs.ac.uns.ftn.sep.bank.service.CardBrandResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bank payment page (step 4). The amount is shown as text only and is never part of the form; the
 * POST is processed by {@link CardPaymentService} and the browser is sent (303) to the same-origin
 * {@code /pay/{id}/done} page, which forwards it to the PSP.
 * The view model never contains entered card data.
 */
@Controller
@RequestMapping("/pay")
public class PaymentPageController {

    private static final Pattern PAYMENT_ID = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");
    private static final String MESSAGE_VIEW = "pay-message";

    private final PaymentRequestRepository requestRepository;
    private final BankMerchantRepository merchantRepository;
    private final CardPaymentService cardPaymentService;
    private final CardBrandResolver brandResolver;
    private final CardFormProperties formProperties;
    private final PspProperties pspProperties;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public PaymentPageController(PaymentRequestRepository requestRepository,
            BankMerchantRepository merchantRepository, CardPaymentService cardPaymentService,
            CardBrandResolver brandResolver, CardFormProperties formProperties, PspProperties pspProperties,
            JsonMapper jsonMapper, Clock clock) {
        this.requestRepository = requestRepository;
        this.merchantRepository = merchantRepository;
        this.cardPaymentService = cardPaymentService;
        this.brandResolver = brandResolver;
        this.formProperties = formProperties;
        this.pspProperties = pspProperties;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @GetMapping("/{paymentId}")
    public ModelAndView page(@PathVariable String paymentId) {
        Optional<PaymentRequest> found = findCardRequest(paymentId);
        if (found.isEmpty()) {
            return unknown();
        }
        PaymentRequest request = found.get();
        if (request.getStatus() != PaymentRequestStatus.CREATED || request.isAttemptUsed()
                || request.isExpiredAt(clock.instant())) {
            return noLongerValid(paymentId);
        }
        BankMerchant merchant = merchantRepository.findById(request.getBankMerchantId()).orElseThrow();
        long secondsLeft = Math.max(0, Duration.between(clock.instant(), request.getExpiresAt()).getSeconds());
        List<Map<String, Object>> brands = brandResolver.brands().stream()
                .map(b -> Map.<String, Object>of("code", b.code(), "name", b.name(), "prefixes", b.prefixes(),
                        "lengths", b.lengths()))
                .toList();
        ModelAndView view = new ModelAndView("pay");
        view.addObject("paymentId", paymentId);
        view.addObject("merchantName", merchant.getName());
        view.addObject("amount", request.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        view.addObject("currency", request.getCurrency());
        view.addObject("secondsLeft", secondsLeft);
        view.addObject("brands", brandResolver.brands());
        view.addObject("brandsJson", jsonMapper.writeValueAsString(brands));
        view.addObject("securityCodeLength", formProperties.securityCodeLength());
        view.addObject("nameMinLength", formProperties.holderNameMinLength());
        view.addObject("nameMaxLength", formProperties.holderNameMaxLength());
        view.addObject("returnUrl", returnUrl(paymentId));
        return view;
    }

    @PostMapping("/{paymentId}")
    public ModelAndView pay(@PathVariable String paymentId,
            @RequestParam(name = "pan", required = false) String pan,
            @RequestParam(name = "cardHolderName", required = false) String cardHolderName,
            @RequestParam(name = "expiry", required = false) String expiry,
            @RequestParam(name = "securityCode", required = false) String securityCode) {
        if (!PAYMENT_ID.matcher(paymentId).matches()) {
            return unknown();
        }
        PaymentFormResult result = cardPaymentService.pay(paymentId,
                new CardForm(pan, cardHolderName, expiry, securityCode));
        return switch (result) {
            case UNKNOWN -> unknown();
            case NO_LONGER_VALID -> noLongerValid(paymentId);
            case PROCESSED -> seeOther("/pay/" + paymentId + "/done");
        };
    }

    /**
     * Same-origin landing page after the form is processed. Chrome applies {@code form-action} to the whole
     * redirect chain of a form POST, so the bank does not redirect the POST off-site; this page navigates to
     * the PSP bank-return URL with a meta refresh (and a visible link as a fallback). It shows no status and
     * no card data.
     */
    @GetMapping("/{paymentId}/done")
    public ModelAndView done(@PathVariable String paymentId) {
        Optional<PaymentRequest> found = findCardRequest(paymentId);
        if (found.isEmpty()) {
            return unknown();
        }
        if (!found.get().isAttemptUsed()) {
            return seeOther("/pay/" + paymentId);
        }
        ModelAndView view = new ModelAndView("pay-done");
        view.addObject("returnUrl", returnUrl(paymentId));
        return view;
    }

    private Optional<PaymentRequest> findCardRequest(String paymentId) {
        return PAYMENT_ID.matcher(paymentId).matches()
                ? requestRepository.findByPaymentId(paymentId).filter(r -> r.getType() == PaymentRequestType.CARD)
                : Optional.empty();
    }

    private static ModelAndView seeOther(String url) {
        RedirectView redirect = new RedirectView(url, true);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        redirect.setExposeModelAttributes(false);
        return new ModelAndView(redirect);
    }

    private ModelAndView unknown() {
        ModelAndView view = new ModelAndView(MESSAGE_VIEW, HttpStatus.NOT_FOUND);
        view.addObject("title", "Nepoznat zahtev za plaćanje");
        view.addObject("message", "Zahtev za plaćanje nije pronađen. Proverite link ili se vratite na prodavca.");
        return view;
    }

    private ModelAndView noLongerValid(String paymentId) {
        ModelAndView view = new ModelAndView(MESSAGE_VIEW, HttpStatus.GONE);
        view.addObject("title", "Forma za plaćanje više nije važeća");
        view.addObject("message", "Ova forma je već iskorišćena ili je istekla. Svaka forma dozvoljava samo jedan "
                + "pokušaj plaćanja.");
        view.addObject("returnUrl", returnUrl(paymentId));
        return view;
    }

    private String returnUrl(String paymentId) {
        return pspProperties.bankReturnUrl() + "?paymentId=" + URLEncoder.encode(paymentId, StandardCharsets.UTF_8);
    }
}
