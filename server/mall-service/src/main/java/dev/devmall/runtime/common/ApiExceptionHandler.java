package dev.devmall.runtime.common;

import java.security.*;
import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {
    public record ErrorView(String code) {}
    @ExceptionHandler(Fault.class) ResponseEntity<ErrorView> fault(Fault ex) { return reply(ex.status,ex.code); }
    @ExceptionHandler({MethodArgumentNotValidException.class,MethodArgumentTypeMismatchException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class,
        org.springframework.web.bind.ServletRequestBindingException.class,
        jakarta.validation.ConstraintViolationException.class})
    public ResponseEntity<ErrorView> invalid(Exception ex) { return reply(400,"INVALID_INPUT"); }
    @ExceptionHandler({DataAccessException.class,org.springframework.transaction.TransactionException.class,
        org.springframework.data.redis.RedisConnectionFailureException.class})
    public ResponseEntity<ErrorView> busy(Exception ex) { return reply(503,"TRY_AGAIN"); }
    public static ResponseEntity<ErrorView> reply(int status,String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ErrorView(code));
    }
}
