package dev.devmall.runtime.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

class ShoppingModelTest {
    @Test void privateRequestsAreLocalOnly() {
        for (var text : new String[]{"订单推荐", "推荐购物车", "推荐 138 0000 0000", "推荐 user@example.com",
                                    "买杯子，地址上海", "选验证码", "推荐一下我的快递", "选 １２３４５６７"}) {
            assertFalse(AssistantServiceImpl.canAskModel(text), text);
        }
        assertTrue(AssistantServiceImpl.canAskModel("预算50元，想买能保温的杯子"));
        assertFalse(AssistantServiceImpl.redact("查订单123456789011").contains("123456"));
        assertEquals("隐私问题已隐藏", AssistantServiceImpl.redact("密码 1234"));
    }

    @Test @SuppressWarnings("unchecked")
    void constrainedOutputAndUsageOnly() throws Exception {
        var client = mock(HttpClient.class);
        var json = new ObjectMapper();
        var model = new ShoppingModel("test-model", "fake-token", json, client);
        var response = (HttpResponse<byte[]>) mock(HttpResponse.class);
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        when(client.send(request.capture(), ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
            .thenReturn(response).thenReturn(response).thenThrow(new HttpTimeoutException("timeout"));
        when(response.statusCode()).thenReturn(200);
        var payload = """
            {"status":"completed","usage":{"input_tokens":92,"output_tokens":17},
             "output":[{"type":"reasoning"},{"type":"message","content":[
                {"type":"output_text","text":"{\\"keyword\\":\\"咖啡\\"}"}]}]}
            """;
        when(response.body()).thenReturn(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            payload.replace("咖啡", "https://invalid").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var result = model.extract("推荐早餐饮品");
        assertEquals("咖啡", result.keyword());
        assertEquals(109, result.input() + result.output());
        assertEquals("https://api.openai.com/v1/responses", request.getValue().uri().toString());
        assertTrue(request.getValue().timeout().isPresent());
        var rejected = model.extract("买点什么");
        assertNull(rejected.keyword());
        assertEquals(2, rejected.status());
        assertEquals(109, rejected.input() + rejected.output());
        assertEquals(0, model.extract("推荐一件").status());
        assertFalse(new ShoppingModel("test", "", json, client).enabled());
    }
}
