package rs.ac.uns.ftn.sep.bank.payment;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.integration.PspCallbackClient;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PspCallback;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;

/** Marks a locked, expired payment request as EXPIRED and notifies the PSP after commit. */
@Component
public class PaymentRequestExpirer {

    private final PspCallbackClient callbackClient;
    private final AuditService auditService;

    public PaymentRequestExpirer(PspCallbackClient callbackClient, AuditService auditService) {
        this.callbackClient = callbackClient;
        this.auditService = auditService;
    }

    /** Must be called inside a DB transaction with the request locked. */
    public void expire(PaymentRequest request) {
        request.setStatus(PaymentRequestStatus.EXPIRED);
        auditService.successInTransaction("bank", AuditActions.PAYMENT_REQUEST_EXPIRED, AuditActions.ENTITY_PAYMENT_REQUEST,
                request.getId(), "stan=" + request.getStan());
        callbackClient.sendAfterCommit(request.getBankMerchantId(), new PspCallback(request.getPaymentId(),
                request.getStan(), PaymentTimestamps.format(request.getPspTimestamp()),
                PaymentRequestStatus.EXPIRED.name(), null, null, null));
    }
}
