package rs.ac.uns.ftn.sep.psp.security;

/** Dashboard JWT scopes; only FULL grants access to the dashboard API. */
public enum TokenScope {
    FULL,
    PASSWORD_CHANGE,
    MFA_SETUP,
    MFA_PENDING
}
