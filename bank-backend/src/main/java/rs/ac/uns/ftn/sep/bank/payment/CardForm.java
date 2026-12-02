package rs.ac.uns.ftn.sep.bank.payment;

/**
 * Card data entered on the bank page. Kept only in memory while the payment is processed; never
 * logged, stored or put into a view model. {@link #toString()} hides every field.
 */
public record CardForm(String pan, String cardHolderName, String expiry, String securityCode) {

    @Override
    public String toString() {
        return "CardForm[***]";
    }
}
