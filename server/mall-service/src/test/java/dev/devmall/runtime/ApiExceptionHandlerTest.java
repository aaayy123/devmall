package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.devmall.runtime.common.ApiErrorController;
import dev.devmall.runtime.common.ApiExceptionHandler;
import dev.devmall.runtime.common.Fault;
import jakarta.servlet.RequestDispatcher;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.error.ErrorAttributes;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class ApiExceptionHandlerTest {
    private final ErrorAttributes errorAttributes = mock(ErrorAttributes.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController(), new ApiErrorController(errorAttributes))
        .setControllerAdvice(new ApiExceptionHandler()).build();

    @Test void keepsBusinessCodesAndNormalizesMvcFailures() throws Exception {
        expectError(mvc.perform(get("/conflict")), 409, "ORDER_STATE_CHANGED");
        expectError(mvc.perform(post("/submit").contentType(MediaType.APPLICATION_JSON).content("{")), 400, "INVALID_INPUT");
        expectError(mvc.perform(get("/missing")), 404, "NOT_FOUND");
        expectError(mvc.perform(post("/conflict")), 405, "METHOD_NOT_ALLOWED").andExpect(header().string("Allow", "GET"));
        expectError(mvc.perform(post("/submit").contentType(MediaType.TEXT_PLAIN).content("plain")), 415, "UNSUPPORTED_MEDIA_TYPE")
            .andExpect(header().string("Accept", "application/json"));
    }

    @Test void distinguishesDatabaseAndRedisOutagesFromProgrammingErrors() throws Exception {
        expectError(mvc.perform(get("/database-unavailable")), 503, "TRY_AGAIN");
        expectError(mvc.perform(get("/redis-unavailable")), 503, "TRY_AGAIN");
        assertRequestId(expectError(mvc.perform(get("/invalid-sql")), 500, "INTERNAL_ERROR").andReturn().getResponse());
    }

    @Test void writesSafeJsonForUnhandledServletErrors() throws Exception {
        when(errorAttributes.getError(any())).thenReturn(new IllegalStateException("internal detail"));
        assertRequestId(expectError(mvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)),
            500, "INTERNAL_ERROR").andReturn().getResponse());
    }

    private static ResultActions expectError(ResultActions result, int statusCode, String code) throws Exception {
        return result.andExpect(status().is(statusCode))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(content().string("{\"code\":\"" + code + "\"}"));
    }

    private static void assertRequestId(MockHttpServletResponse response) {
        String requestId = response.getHeader("X-Request-Id");
        assertEquals(UUID.fromString(requestId).toString(), requestId);
    }

    @RestController
    static class TestController {
        @GetMapping("/conflict") String conflict() { throw Fault.conflict("ORDER_STATE_CHANGED"); }
        @PostMapping(path = "/submit", consumes = MediaType.APPLICATION_JSON_VALUE)
        Payload submit(@RequestBody Payload payload) { return payload; }

        @GetMapping("/database-unavailable") void databaseUnavailable() {
            throw new DataAccessResourceFailureException("database connection details");
        }

        @GetMapping("/redis-unavailable") void redisUnavailable() {
            throw new RedisConnectionFailureException("redis connection details");
        }

        @GetMapping("/invalid-sql") void invalidSql() {
            throw new BadSqlGrammarException("query failed", "SELECT private_column", new SQLException());
        }
    }

    record Payload(String value) {}
}
