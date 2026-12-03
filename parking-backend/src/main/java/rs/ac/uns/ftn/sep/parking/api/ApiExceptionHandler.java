package rs.ac.uns.ftn.sep.parking.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail statusError(ResponseStatusException exception) {
        String reason = exception.getReason();
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), reason == null ? "Zahtev nije uspeo." : reason);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidInput(MethodArgumentNotValidException exception) {
        ProblemDetail result = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Uneti podaci nisu ispravni.");
        result.setTitle("Neispravni podaci");
        return result;
    }
}
