package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Test;

public class ChatCompletionsTest extends AgentTest {

    private static ChatMessage userMessage(String text) {
        ChatMessage message = new ChatMessage();
        message.setRole("user");
        message.setContent(text);
        return message;
    }

    @Test
    public void openai_compat_completion_against_local_stub() throws Exception {
        LocalHttpStub.CapturedRequest captured = new LocalHttpStub.CapturedRequest();
        try (LocalHttpStub stub = new LocalHttpStub("/", exchange -> {
            captured.record(exchange);
            String json = """
                    {"choices":[{"message":{"content":"pong"}}],
                     "usage":{"prompt_cache_hit_tokens":70,"prompt_cache_miss_tokens":10,
                              "prompt_tokens_details":{"cached_tokens":70},"completion_tokens":9,
                              "completion_tokens_details":{"reasoning_tokens":3}}}
                    """;
            return json.getBytes(StandardCharsets.UTF_8);
        })) {
            AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                    "deepseek",
                    Map.of(
                            AgentProvider.DS,
                            AgentCatalogDocuments.slot(
                                    "super-secret-api-key",
                                    stub.baseUrl(),
                                    "deepseek-chat",
                                    false,
                                    false)),
                    false,
                    false,
                    0L);
            ChatCompletions completions = new ChatCompletions(HttpClient.newHttpClient());
            CompletionResult result =
                    completions.complete(catalog, List.of(userMessage("ping")));
            assertEquals("pong", result.getText());
            assertEquals("ds", result.getProviderId());
            assertEquals(Integer.valueOf(80), result.getUsage().getInputTokens());
            assertEquals(Integer.valueOf(70), result.getUsage().getCacheReadTokens());
            assertEquals(Integer.valueOf(10), result.getUsage().getCacheMissTokens());
            assertEquals(Integer.valueOf(3), result.getUsage().getReasoningTokens());
            assertEquals(Integer.valueOf(89), result.getUsage().getTotalTokens());
            JsonObject body = JsonParser.parseString(captured.body.get()).getAsJsonObject();
            assertEquals("deepseek-chat", body.get("model").getAsString());
            assertFalse(body.get("stream").getAsBoolean());
            assertEquals(
                    "Bearer super-secret-api-key",
                    captured.authorization.get());
            assertFalse(captured.body.get().contains("super-secret-api-key"));
        }
    }

    @Test
    public void bailian_alias_routes_openai_compat_stub() throws Exception {
        LocalHttpStub.CapturedRequest captured = new LocalHttpStub.CapturedRequest();
        try (LocalHttpStub stub = new LocalHttpStub("/", exchange -> {
            captured.record(exchange);
            assertEquals("/v1/chat/completions", exchange.getRequestURI().getPath());
            return """
                    {"choices":[{"message":{"content":"ok"}}],
                     "usage":{"prompt_tokens":100,"prompt_tokens_details":{"cached_tokens":60},
                              "completion_tokens":20,"total_tokens":120}}
                    """.getBytes(StandardCharsets.UTF_8);
        })) {
            AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                    "qwen",
                    Map.of(
                            AgentProvider.BAILIAN,
                            AgentCatalogDocuments.slot("k", stub.baseUrl(), "qwen-flash", false, false)),
                    false,
                    false,
                    0L);
            CompletionResult result = new ChatCompletions()
                    .complete(catalog, List.of(userMessage("hi")));
            assertEquals("ok", result.getText());
            assertEquals("bailian", result.getProviderId());
            assertEquals(Integer.valueOf(100), result.getUsage().getInputTokens());
            assertEquals(Integer.valueOf(60), result.getUsage().getCacheReadTokens());
            assertEquals(Integer.valueOf(40), result.getUsage().getCacheMissTokens());
            assertEquals(Integer.valueOf(20), result.getUsage().getOutputTokens());
            assertEquals(Integer.valueOf(120), result.getUsage().getTotalTokens());
            JsonObject body = JsonParser.parseString(captured.body.get()).getAsJsonObject();
            assertEquals("qwen-flash", body.get("model").getAsString());
            assertFalse(body.get("enable_thinking").getAsBoolean());
        }
    }

    @Test
    public void claude_completion_uses_messages_path_and_x_api_key() throws Exception {
        LocalHttpStub.CapturedRequest captured = new LocalHttpStub.CapturedRequest();
        try (LocalHttpStub stub = new LocalHttpStub("/anthropic/", exchange -> {
            captured.record(exchange);
            assertTrue(exchange.getRequestURI().getPath().endsWith("/v1/messages"));
            return """
                    {"content":[{"type":"text","text":"claude-reply"}],
                     "usage":{"input_tokens":6,"output_tokens":9,"cache_read_input_tokens":100,
                              "cache_creation_input_tokens":10,"cache_creation":{"ephemeral_5m_input_tokens":10}}}
                    """.getBytes(StandardCharsets.UTF_8);
        })) {
            AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                    "claude",
                    Map.of(
                            AgentProvider.CLAUDE,
                            AgentCatalogDocuments.slot(
                                    "claude-secret",
                                    stub.baseUrl(),
                                    "claude-sonnet",
                                    false,
                                    false)),
                    false,
                    false,
                    0L);
            CompletionResult result = new ChatCompletions()
                    .complete(catalog, List.of(userMessage("hello")));
            assertEquals("claude-reply", result.getText());
            assertEquals(Integer.valueOf(116), result.getUsage().getInputTokens());
            assertEquals(Integer.valueOf(100), result.getUsage().getCacheReadTokens());
            assertEquals(Integer.valueOf(10), result.getUsage().getCacheWriteTokens());
            assertEquals(Integer.valueOf(125), result.getUsage().getTotalTokens());
            assertEquals("claude-secret", captured.xApiKey.get());
            JsonObject body = JsonParser.parseString(captured.body.get()).getAsJsonObject();
            assertEquals("claude-sonnet", body.get("model").getAsString());
        }
    }

    @Test
    public void google_completion_posts_generate_content_shape() throws Exception {
        LocalHttpStub.CapturedRequest captured = new LocalHttpStub.CapturedRequest();
        try (LocalHttpStub stub = new LocalHttpStub("/google/", exchange -> {
            captured.record(exchange);
            assertTrue(exchange.getRequestURI().getPath().contains(":generateContent"));
            return """
                    {"candidates":[{"content":{"parts":[{"text":"gemini"}]}}],
                     "usageMetadata":{"promptTokenCount":60,"cachedContentTokenCount":40,"candidatesTokenCount":20,
                                      "totalTokenCount":120,"thoughtsTokenCount":38,"toolUsePromptTokenCount":2}}
                    """.getBytes(StandardCharsets.UTF_8);
        })) {
            AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                    "google",
                    Map.of(
                            AgentProvider.GOOGLE,
                            AgentCatalogDocuments.slot(
                                    "g-key",
                                    stub.baseUrl(),
                                    "gemini-2.5-flash",
                                    false,
                                    false)),
                    false,
                    false,
                    0L);
            CompletionResult result = new ChatCompletions()
                    .complete(catalog, List.of(userMessage("go")));
            assertEquals("gemini", result.getText());
            assertEquals(Integer.valueOf(60), result.getUsage().getInputTokens());
            assertEquals(Integer.valueOf(40), result.getUsage().getCacheReadTokens());
            assertEquals(Integer.valueOf(20), result.getUsage().getOutputTokens());
            assertEquals(Integer.valueOf(38), result.getUsage().getReasoningTokens());
            assertEquals(Integer.valueOf(120), result.getUsage().getTotalTokens());
            JsonObject body = JsonParser.parseString(captured.body.get()).getAsJsonObject();
            assertTrue(body.has("contents"));
        }
    }

    @Test
    public void openai_request_includes_tools_from_definitions() throws Exception {
        LocalHttpStub.CapturedRequest captured = new LocalHttpStub.CapturedRequest();
        try (LocalHttpStub stub = new LocalHttpStub("/", exchange -> {
            captured.record(exchange);
            return "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
        })) {
            AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                    "openai",
                    Map.of(
                            AgentProvider.OPENAI,
                            AgentCatalogDocuments.slot(
                                    "openai-key", stub.baseUrl(), "gpt-4o-mini", false, false)),
                    false,
                    false,
                    0L);
            ToolDefinition tool = new ToolDefinition(
                    "echo",
                    "Echo a value",
                    Group.SENSE,
                    ToolCapability.NONE,
                    Map.of(
                            "type",
                            "object",
                            "properties",
                            Map.of("value", Map.of("type", "string")),
                            "required",
                            List.of("value")),
                    null,
                    null);
            CompletionResult result = new ChatCompletions()
                    .complete(catalog, List.of(userMessage("hi")), List.of(tool));
            assertEquals("ok", result.getText());
            assertNull(result.getUsage().getInputTokens());
            assertNull(result.getUsage().getTotalTokens());
            JsonObject body = JsonParser.parseString(captured.body.get()).getAsJsonObject();
            assertTrue(body.has("tools"));
            assertEquals("echo", body.getAsJsonArray("tools")
                    .get(0)
                    .getAsJsonObject()
                    .getAsJsonObject("function")
                    .get("name")
                    .getAsString());
            assertEquals(
                    "Echo a value",
                    body.getAsJsonArray("tools")
                            .get(0)
                            .getAsJsonObject()
                            .getAsJsonObject("function")
                            .get("description")
                            .getAsString());
        }
    }

    @Test(expected = mcbot.agent.exception.AgentException.class)
    public void does_not_call_http_when_slot_not_ready() throws IOException {
        AgentCatalogDocument catalog = AgentCatalogDocuments.of(
                "openai",
                Map.of(
                        AgentProvider.OPENAI,
                        AgentCatalogDocuments.slot("", "http://127.0.0.1:1", "gpt", false, false)),
                false,
                false,
                0L);
        new ChatCompletions().complete(catalog, List.of(userMessage("x")));
    }
}
