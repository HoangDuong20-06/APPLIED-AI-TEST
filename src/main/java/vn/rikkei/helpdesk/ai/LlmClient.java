package vn.rikkei.helpdesk.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.helpdesk.common.BusinessException;

/**
 * Gọi API Chat Completions kiểu OpenAI (Mục 4.3.2).
 * Khoá và model luôn lấy từ cấu hình, không bao giờ ghi vào mã hay nội dung lỗi.
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;
    private final HttpClient httpClient;

    public LlmClient(ObjectMapper objectMapper,
                     @Value("${llm.base-url}") String baseUrl,
                     @Value("${llm.api-key}") String apiKey,
                     @Value("${llm.model}") String model,
                     @Value("${llm.timeout-seconds}") int timeoutSeconds) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds <= 0 ? 20 : timeoutSeconds;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(this.timeoutSeconds))
                .build();
    }

    public String model() {
        return model;
    }

    /**
     * Gửi system + user prompt, trả về nội dung ở choices[0].message.content.
     * LLM lỗi mạng/quá thời gian/mã HTTP lỗi: ném 503 AI_UNAVAILABLE.
     * Riêng 429 được chờ (tối đa 3 giây, theo Retry-After nếu có) và thử lại một lần.
     */
    public String complete(String systemPrompt, String userPrompt) {
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", 0.2,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)));

        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            throw unavailable("Không tạo được yêu cầu gửi LLM", ex);
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            HttpResponse<String> res = gui(json);
            int code = res.statusCode();
            if (code == 429 && attempt == 0) {
                choTheoRetryAfter(res);
                continue;
            }
            if (code < 200 || code >= 300) {
                throw unavailable("Dịch vụ AI trả mã lỗi " + code, null);
            }
            return docNoiDung(res.body());
        }
        throw unavailable("Dịch vụ AI tạm thời không phản hồi", null);
    }

    private HttpResponse<String> gui(String json) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            return httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw unavailable("Cấu hình địa chỉ dịch vụ AI không hợp lệ", ex);
        } catch (IOException ex) {
            throw unavailable("Không kết nối được dịch vụ AI hoặc quá thời gian chờ", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable("Yêu cầu gọi AI bị ngắt", ex);
        }
    }

    /** Nội dung thiếu hoặc không phải chuỗi: coi là đầu ra không dùng được. */
    private String docNoiDung(String responseBody) {
        try {
            JsonNode content = objectMapper.readTree(responseBody)
                    .path("choices").path(0).path("message").path("content");
            if (content.isTextual()) {
                return content.asText();
            }
        } catch (Exception ex) {
            log.warn("Không đọc được phản hồi LLM: {}", ex.getClass().getSimpleName());
        }
        throw new AiBadOutputException("LLM trả nội dung không dùng được");
    }

    private void choTheoRetryAfter(HttpResponse<String> res) {
        long millis = 1000L;
        String header = res.headers().firstValue("Retry-After").orElse(null);
        if (header != null) {
            try {
                millis = Long.parseLong(header.trim()) * 1000L;
            } catch (NumberFormatException ignored) {
                // Retry-After dạng ngày giờ: dùng mức chờ mặc định.
            }
        }
        millis = Math.max(0, Math.min(millis, 3000L));
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable("Yêu cầu gọi AI bị ngắt", ex);
        }
    }

    private BusinessException unavailable(String message, Throwable cause) {
        if (cause != null) {
            log.warn("{}: {}", message, cause.getClass().getSimpleName());
        } else {
            log.warn(message);
        }
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", message);
    }

    /** Dùng nội bộ để phân biệt lỗi đầu ra (được phép hỏi lại) với lỗi dịch vụ. */
    public static class AiBadOutputException extends RuntimeException {
        public AiBadOutputException(String message) {
            super(message);
        }
    }
}
