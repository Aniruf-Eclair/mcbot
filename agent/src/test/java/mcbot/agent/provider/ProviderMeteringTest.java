package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.TokenUsage;
import org.junit.Test;

public class ProviderMeteringTest extends AgentTest {
    @Test
    public void everySummaryProviderEnforcesItsOutputBudgetWithoutChangingChat() throws Exception {
        for (var provider : List.of(AgentProvider.DS, AgentProvider.BAILIAN, AgentProvider.OPENAI,
                AgentProvider.CLAUDE, AgentProvider.GOOGLE)) {
            var captured = new LocalHttpStub.CapturedRequest();
            var calls = new AtomicInteger();
            try (var stub = new LocalHttpStub("/", exchange -> {
                captured.record(exchange);
                boolean truncated = calls.incrementAndGet() == 3;
                return """
                        {"choices":[{"finish_reason":"%s","message":{"content":"ok"}}],
                         "candidates":[{"finishReason":"%s","content":{"parts":[{"text":"ok"}]}}],
                         "stop_reason":"%s","content":[{"type":"text","text":"ok"}]}
                        """.formatted(truncated ? "length" : "stop", truncated ? "MAX_TOKENS" : "STOP",
                                truncated ? "max_tokens" : "end_turn").getBytes(StandardCharsets.UTF_8);
            })) {
                var client = new CatalogQueryModelClient(catalog(stub.baseUrl(), provider, "model"));
                var player = new ChatMessage();
                player.setRole("user");
                player.setContent("input");
                var messages = List.of(player);
                client.completeSummary("summarize", messages, 137);
                var summary = JsonParser.parseString(captured.body.get()).getAsJsonObject();
                assertFalse(summary.has("tools"));
                int limit = switch (provider) {
                    case OPENAI -> summary.get("max_completion_tokens").getAsInt();
                    case GOOGLE -> summary.getAsJsonObject("generationConfig").get("maxOutputTokens").getAsInt();
                    default -> summary.get("max_tokens").getAsInt();
                };
                assertEquals(137, limit);
                client.complete("chat", messages);
                var chat = JsonParser.parseString(captured.body.get()).getAsJsonObject();
                assertFalse(chat.has("max_completion_tokens"));
                assertFalse(chat.has("generationConfig"));
                if (provider == AgentProvider.CLAUDE) {
                    assertEquals(QueryLimits.RESERVED_OUTPUT_TOKENS, chat.get("max_tokens").getAsInt());
                } else {
                    assertFalse(chat.has("max_tokens"));
                }
                assertThrows(AgentException.class, () -> client.completeSummary("summarize", messages, 137));
            }
        }
    }

    @Test
    public void malformedCountersDoNotTurnIntoZeroOrInvalidateText() {
        for (String counters : List.of("null", "[]", "true", "{}", """
                {"prompt_tokens":"99","completion_tokens":-8,"total_tokens":2.7,
                 "prompt_cache_hit_tokens":true,"prompt_cache_miss_tokens":999999999999999,
                 "prompt_tokens_details":[],"completion_tokens_details":"bad"}
                """)) {
            var json = JsonParser.parseString("""
                    {"choices":[{"message":{"content":"valid"}}],"usage":%s}
                    """.formatted(counters)).getAsJsonObject();
            var result = OpenAiCompletionParser.parseChatCompletion(json, "ds");
            assertEquals("valid", result.getText());
            assertEquals(new TokenUsage(), result.getUsage());
        }
        var invalid = JsonParser.parseString("""
                {"usage":{"input_tokens":123,"cache_read_input_tokens":"bad","output_tokens":0},
                 "usageMetadata":{"promptTokenCount":0,"totalTokenCount":1234567890123}}
                """).getAsJsonObject();
        assertNull(ProviderUsage.claude(invalid).getInputTokens());
        assertEquals(Integer.valueOf(0), ProviderUsage.claude(invalid).getOutputTokens());
        assertEquals(Integer.valueOf(0), ProviderUsage.google(invalid).getInputTokens());
        assertNull(ProviderUsage.google(invalid).getTotalTokens());
        var inconsistent = JsonParser.parseString("""
                {"usage":{"prompt_tokens":12,"prompt_cache_hit_tokens":25,"prompt_cache_miss_tokens":999999},
                 "usageMetadata":{"promptTokenCount":12,"cachedContentTokenCount":25}}
                """).getAsJsonObject();
        assertNull(ProviderUsage.openAi(inconsistent).getCacheReadTokens());
        assertNull(ProviderUsage.openAi(inconsistent).getCacheMissTokens());
        assertNull(ProviderUsage.google(inconsistent).getCacheReadTokens());
    }

    @Test
    public void calibrationIgnoresTinyAndExtremeSamplesAndKeepsAnOutputReserve() {
        var budget = new ModelBudget();
        var model = new ResolvedProvider(AgentProvider.DS, "unused", "unused", "model");
        int initial = budget.inputBudget(model);
        var usage = new TokenUsage();
        budget.observe(model, 1000, usage);
        usage.setInputTokens(22);
        budget.observe(model, 12, usage);
        usage.setInputTokens(Integer.MAX_VALUE);
        budget.observe(model, 1000, usage);
        usage.setInputTokens(1);
        budget.observe(model, 1000, usage);
        assertEquals(initial, budget.inputBudget(model));
        usage.setInputTokens(3000);
        for (int i = 0; i < 100; i++) budget.observe(model, 1000, usage);
        int floor = budget.inputBudget(model);
        assertTrue(floor < initial);
        int capacity = QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS - QueryLimits.RESERVED_OUTPUT_TOKENS;
        assertTrue(floor >= (int) (capacity / QueryLimits.MAX_INPUT_SCALE));
        usage.setInputTokens(600);
        for (int i = 0; i < 100; i++) budget.observe(model, 1000, usage);
        assertTrue(budget.inputBudget(model) > initial);
        assertTrue(budget.inputBudget(model) <= capacity);
    }

    @Test
    public void feedbackBelongsToTheSelectedWorldAndModelAndExcludesSummaries() throws Exception {
        var logs = new ArrayList<String>();
        var player = new ChatMessage();
        player.setRole("user");
        player.setContent("玩家正文".repeat(180));
        var messages = List.of(player);
        int estimate = ConversationWindow.estimateTokens(messages, "私有提示", null);
        var calls = new AtomicInteger();
        try (var stub = new LocalHttpStub("/", exchange -> {
            calls.incrementAndGet();
            return """
                    {"choices":[{"message":{"content":"模型回复"}}],
                     "usage":{"prompt_tokens":%d,"completion_tokens":4}}
                    """.formatted(estimate * 2).getBytes(StandardCharsets.UTF_8);
        })) {
            var http = HttpClient.newHttpClient();
            var world = new ChatCompletions(http, logs::add);
            var catalog = catalog(stub.baseUrl(), AgentProvider.BAILIAN, "qwen3.8-flash");
            var client = new CatalogQueryModelClient(catalog, world);
            int initial = client.inputBudget();
            assertEquals(1_000_000, client.contextWindowTokens());
            assertEquals(793_446, initial);
            var answer = client.complete("私有提示", messages);
            int next = client.inputBudget();
            assertTrue(next < initial);
            assertTrue(next > 32_000);
            var summary = client.completeSummary("私有提示", messages);
            assertEquals(next, client.inputBudget());
            assertNotEquals(answer.getRequestId(), summary.getRequestId());
            assertEquals(2, calls.get());
            assertEquals(4, logs.size());
            assertTrue(logs.get(0).contains("request_id=" + answer.getRequestId() + " phase=chat"));
            assertTrue(logs.get(0).contains("provider=bailian model=qwen3.8-flash messages=2"));
            assertTrue(logs.get(0).contains("estimated_input_tokens=" + estimate + " "));
            assertTrue(logs.get(1).contains("request_id=" + answer.getRequestId()));
            assertTrue(logs.get(1).contains("http_status=200 outcome=ok input_tokens=" + estimate * 2));
            assertTrue(logs.get(1).contains("cache_read_tokens=unknown"));
            assertTrue(logs.get(2).contains("request_id=" + summary.getRequestId() + " phase=summary"));
            assertTrue(logs.get(3).contains("request_id=" + summary.getRequestId()));
            assertTrue(logs.get(3).contains(" ms="));
            assertClean(logs);
            assertEquals(next, new CatalogQueryModelClient(catalog, world).inputBudget());
            assertEquals(initial, new CatalogQueryModelClient(catalog, new ChatCompletions(http)).inputBudget());
            int unknown = (int) ((QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS - QueryLimits.RESERVED_OUTPUT_TOKENS)
                    / QueryLimits.INITIAL_INPUT_SCALE);
            assertEquals(unknown, world.inputBudget(catalog(stub.baseUrl(), AgentProvider.BAILIAN, "another")));
            assertEquals(initial, world.inputBudget(catalog(stub.baseUrl(), AgentProvider.DS, "qwen3.8-flash")));
            assertEquals(next, client.inputBudget());
        }
    }

    @Test
    public void bailianFlashLeavesAdditionalRoomForThinking() {
        var budget = new ModelBudget();
        var thinking = new ResolvedProvider(AgentProvider.BAILIAN, "unused", "unused", "qwen3.8-flash", true, false);
        assertEquals((int) (983_616 / QueryLimits.INITIAL_INPUT_SCALE), budget.inputBudget(thinking));
    }

    @Test
    public void failedCallsRetainStatusButNeverLogUserFieldsOrResponses() throws Exception {
        var logs = new ArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var status = new AtomicInteger(402);
        server.createContext("/", exchange -> {
            byte[] body = "模型回复".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), body.length);
            try (exchange) { exchange.getResponseBody().write(body); }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/private-url";
            var catalog = catalog(url, AgentProvider.DS, "sk-private-key\nmodel=forged");
            var client = new CatalogQueryModelClient(catalog, new ChatCompletions(HttpClient.newHttpClient(), logs::add));
            var error = assertThrows(AgentException.class, () -> client.complete("私有提示", List.of()));
            assertEquals(Integer.valueOf(402), error.getHttpStatus());
            assertTrue(logs.get(0).contains("model=custom-"));
            assertTrue(logs.get(1).contains("http_status=402 outcome=error reason=INSUFFICIENT_BALANCE"));
            status.set(201);
            assertThrows(AgentException.class, () -> client.completeSummary("私有提示", List.of()));
            assertEquals(4, logs.size());
            assertTrue(logs.get(3).contains("http_status=201 outcome=error reason=INVALID_RESPONSE"));
            assertClean(logs);
        } finally {
            server.stop(0);
        }
    }

    private static void assertClean(List<String> logs) {
        for (var line : logs) {
            for (String secret : List.of("私有提示", "玩家正文", "模型回复", "sk-private-key", "private-url", "forged", "127.0.0.1", "\n")) {
                assertFalse(line.contains(secret));
            }
        }
    }

    private static AgentCatalogDocument catalog(String url, AgentProvider provider, String model) {
        return AgentCatalogDocuments.of(provider.id(), Map.of(provider,
                AgentCatalogDocuments.slot("sk-private-key", url, model, false, false)), false, false, 0L);
    }
}
