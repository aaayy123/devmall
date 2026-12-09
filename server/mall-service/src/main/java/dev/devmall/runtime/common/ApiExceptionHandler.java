package dev.devmall.runtime.common;

import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(Fault.class)
    ResponseEntity<ApiError> fault(Fault ex) {
        return ApiError.response(HttpStatusCode.valueOf(ex.status), HttpHeaders.EMPTY, ex.code);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> invalid() {
        return ApiError.response(HttpStatus.BAD_REQUEST, HttpHeaders.EMPTY, "INVALID_INPUT");
    }

    @ExceptionHandler({TransientDataAccessException.class, RecoverableDataAccessException.class,
        DataAccessResourceFailureException.class, RedisConnectionFailureException.class,
        CannotCreateTransactionException.class, TransactionTimedOutException.class})
    ResponseEntity<ApiError> busy() {
        return ApiError.response(HttpStatus.SERVICE_UNAVAILABLE, HttpHeaders.EMPTY, "TRY_AGAIN");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ApiError> dataFailure(Exception ex) {
        return ApiError.forStatus(HttpStatus.INTERNAL_SERVER_ERROR, HttpHeaders.EMPTY, ex);
    }

    @Override
    @Nullable
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<ApiError> response = ApiError.forStatus(status, headers, ex);
        return super.handleExceptionInternal(ex, response.getBody(), response.getHeaders(), status, request);
    }
}
