package rs.ac.uns.ftn.sep.bank.payment;

import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestStatus;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;
import rs.ac.uns.ftn.sep.bank.domain.QrPaymentStatus;
import rs.ac.uns.ftn.sep.bank.repository.QrPaymentRepository;
import rs.ac.uns.ftn.sep.bank.integration.PspCallbackClient;
import rs.ac.uns.ftn.sep.bank.payment.PaymentRequestDtos.PspCallback;
import rs.ac.uns.ftn.sep.bank.service.AuditActions;
import rs.ac.uns.ftn.sep.bank.service.AuditService;

/** Marks a locked, expired payment request as EXPIRED and notifies the PSP after commit. */
@Component
public class PaymentRequestExpirer {

    private final PspCallbackClient callbackClient;
    private final AuditService auditService;

    private final QrPaymentRepository qrPayments;

    public PaymentRequestExpirer(PspCallbackClient callbackClient, AuditService auditService,
            QrPaymentRepository qrPayments) {
        this.qrPayments = qrPayments;
        this.callbackClient = callbackClient;
        this.auditService = auditService;
    }

    /** Must be called inside a DB transaction with the request locked. */
    public void expire(PaymentRequest request) {
        request.setStatus(PaymentRequestStatus.EXPIRED);
        if (request.getType() == PaymentRequestType.QR) {
            qrPayments.findByPaymentRequestId(request.getId()).ifPresent(qr -> qr.setStatus(QrPaymentStatus.EXPIRED));
        }
        auditService.successInTransaction("bank", AuditActions.PAYMENT_REQUEST_EXPIRED, AuditActions.ENTITY_PAYMENT_REQUEST,
                request.getId(), "stan=" + request.getStan());
        callbackClient.sendAfterCommit(request.getBankMerchantId(), request.getType(), new PspCallback(request.getPaymentId(),
                request.getStan(), PaymentTimestamps.format(request.getPspTimestamp()),
                PaymentRequestStatus.EXPIRED.name(), null, null, null));
    }
}
