package rs.ac.uns.ftn.sep.bank.api;

import org.springframework.http.HttpStatus;

/** Business error of the REST API, returned as an RFC 7807 ProblemDetail (never with sensitive data). */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String detail) {
        super(detail);
        this.status = status;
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
}
