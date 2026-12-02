package rs.ac.uns.ftn.sep.bank.service;

/** Luhn (mod 10) check of a card number. Accepts digits only. */
public final class LuhnValidator {

    private LuhnValidator() {
    }

    public static boolean isValid(String pan) {
        if (pan == null || pan.isEmpty()) {
            return false;
        }
        int sum = 0;
        boolean doubleDigit = false;
        for (int i = pan.length() - 1; i >= 0; i--) {
            char c = pan.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
            int digit = c - '0';
            if (doubleDigit) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }
}
