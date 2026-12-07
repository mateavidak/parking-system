package rs.ac.uns.ftn.sep.psp.service;

/** Audit log action names and entity types. */
public final class AuditActions {

    public static final String MERCHANT_API_AUTH = "MERCHANT_API_AUTH";
    public static final String LOGIN = "LOGIN";
    public static final String LOGIN_MFA = "LOGIN_MFA";
    public static final String LOGOUT = "LOGOUT";
    public static final String TOKEN_REFRESH = "TOKEN_REFRESH";
    public static final String PASSWORD_CHANGE = "PASSWORD_CHANGE";
    public static final String MFA_SETUP = "MFA_SETUP";
    public static final String MFA_CONFIRM = "MFA_CONFIRM";
    public static final String ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    public static final String SUPER_ADMIN_BOOTSTRAP = "SUPER_ADMIN_BOOTSTRAP";
    public static final String DEV_DATA_SEED = "DEV_DATA_SEED";
    public static final String MERCHANT_REGISTERED = "MERCHANT_REGISTERED";
    public static final String MERCHANT_STATUS_CHANGE = "MERCHANT_STATUS_CHANGE";
    public static final String MERCHANT_ADMIN_PASSWORD_RESET = "MERCHANT_ADMIN_PASSWORD_RESET";
    public static final String ADMIN_MFA_RESET = "ADMIN_MFA_RESET";
    public static final String MERCHANT_SETTINGS_UPDATE = "MERCHANT_SETTINGS_UPDATE";
    public static final String MERCHANT_CREDENTIALS_ROTATE = "MERCHANT_CREDENTIALS_ROTATE";
    public static final String PAYMENT_METHOD_ADDED = "PAYMENT_METHOD_ADDED";
    public static final String PAYMENT_METHOD_EDIT = "PAYMENT_METHOD_EDIT";
    public static final String PAYMENT_METHOD_GLOBAL_STATUS = "PAYMENT_METHOD_GLOBAL_STATUS";
    public static final String PAYMENT_METHOD_UPDATE = "PAYMENT_METHOD_UPDATE";
    public static final String PAYMENT_METHOD_DEACTIVATE = "PAYMENT_METHOD_DEACTIVATE";
    public static final String ACCESS_DENIED = "ACCESS_DENIED";

    public static final String ENTITY_MERCHANT = "MERCHANT";
    public static final String ENTITY_USER = "PSP_USER";
    public static final String ENTITY_PAYMENT_METHOD = "PAYMENT_METHOD";
    public static final String ENTITY_MERCHANT_PAYMENT_METHOD = "MERCHANT_PAYMENT_METHOD";

    private AuditActions() {
    }
}
