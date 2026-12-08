package dev.devmall.runtime.common;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;

public record ApiError(String code) {
    private static final Logger LOG = LoggerFactory.getLogger(ApiError.class);

    public static ResponseEntity<ApiError> forStatus(HttpStatusCode status, HttpHeaders headers,
            @Nullable Throwable failure) {
        String code = switch (status.value()) {
            case 401 -> "AUTH_REQUIRED";
            case 403 -> "FORBIDDEN";
            case 404 -> "NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 406 -> "NOT_ACCEPTABLE";
            case 413 -> "BODY_TOO_LARGE";
            case 415 -> "UNSUPPORTED_MEDIA_TYPE";
            case 429 -> "RATE_LIMITED";
            case 503 -> "TRY_AGAIN";
            default -> status.is5xxServerError() ? "INTERNAL_ERROR" : "INVALID_INPUT";
        };
        if (!status.is5xxServerError() || status.value() == 503) {
            return response(status, headers, code);
        }
        String requestId = UUID.randomUUID().toString();
        LOG.error("API request failed, requestId={}, status={}, exception={}", requestId, status.value(),
            failure == null ? "unavailable" : failure.getClass().getName());
        HttpHeaders tracedHeaders = new HttpHeaders();
        tracedHeaders.putAll(headers);
        tracedHeaders.set("X-Request-Id", requestId);
        return response(status, tracedHeaders, code);
    }

    public static ResponseEntity<ApiError> response(HttpStatusCode status, HttpHeaders headers, String code) {
        return ResponseEntity.status(status).headers(headers).cacheControl(CacheControl.noStore())
            .contentType(MediaType.APPLICATION_JSON).body(new ApiError(code));
    }
}
