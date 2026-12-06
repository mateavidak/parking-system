package rs.ac.uns.ftn.sep.bank.api;

import org.springframework.http.HttpStatus;

/** Business error of the REST API, returned as an RFC 7807 ProblemDetail (never with sensitive data). */
public class ApiException extends RuntimeException {

    /** Machine-readable error code ({@code code} in the ProblemDetail), or {@code null}. */
    public static final String UNSUPPORTED_CURRENCY = "UNSUPPORTED_CURRENCY";

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String detail) {
        this(status, null, detail);
    }

    public ApiException(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public static ApiException unprocessable(String code, String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, code, detail);
    }

    public static ApiException badRequest(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, detail);
    }

    public static ApiException unauthorized(String detail) {
        return new ApiException(HttpStatus.UNAUTHORIZED, detail);
    }

    public static ApiException notFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, detail);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
