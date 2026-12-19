package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.ModelImage;
import org.junit.Test;

public class ModelImagesTest extends AgentTest {
    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC";
    private static final String CAPTION = "frame 31, mark 1 = sheep";
    private static final ModelImage IMAGE = new ModelImage(Base64.getDecoder().decode(PNG), CAPTION);

    @Test
    public void attachesOneFrameAfterToolResultsWithoutChangingHistoryOrSummaries() throws Exception {
        var captured = new LocalHttpStub.CapturedRequest();
        try (var server = new LocalHttpStub("/", exchange -> {
            captured.record(exchange);
            return """
                    {"choices":[{"message":{"content":"ok"}}],"content":[{"type":"text","text":"ok"}],
                     "candidates":[{"content":{"parts":[{"text":"ok"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8);
        })) {
            var messages = history();
            var original = new Gson().toJson(messages);
            var logs = new ArrayList<String>();
            var http = new ChatCompletions(HttpClient.newHttpClient(), logs::add);
            for (var provider : List.of(AgentProvider.OPENAI, AgentProvider.BAILIAN, AgentProvider.DS,
                    AgentProvider.CLAUDE, AgentProvider.GOOGLE)) {
                var disabled = client(provider, server, false, http);
                assertFalse(disabled.supportsImageInput());
                disabled.complete("sys", messages, List.of(), IMAGE);
                var plain = captured.body.get();
                assertFalse(plain.contains(PNG));
                assertFalse(plain.contains(CAPTION));
                var client = client(provider, server, true, http);
                assertTrue(client.supportsImageInput());
                client.complete("sys", messages, List.of(), IMAGE);
                String raw = captured.body.get();
                var body = JsonParser.parseString(raw).getAsJsonObject();
                boolean google = provider == AgentProvider.GOOGLE;
                var rows = body.getAsJsonArray(google ? "contents" : "messages");
                var last = rows.get(rows.size() - 1).getAsJsonObject();
                assertEquals("user", last.get("role").getAsString());
                var blocks = last.getAsJsonArray(google ? "parts" : "content");
                assertEquals(CAPTION, blocks.get(blocks.size() - 2).getAsJsonObject().get("text").getAsString());
                var image = blocks.get(blocks.size() - 1).getAsJsonObject();
                switch (provider) {
                    case CLAUDE -> {
                        assertEquals("tool_result", blocks.get(0).getAsJsonObject().get("type").getAsString());
                        assertEquals("image", image.get("type").getAsString());
                        var source = image.getAsJsonObject("source");
                        assertEquals("image/png", source.get("media_type").getAsString());
                        assertEquals("base64", source.get("type").getAsString());
                        assertEquals(PNG, source.get("data").getAsString());
                    }
                    case GOOGLE -> {
                        assertTrue(blocks.get(0).getAsJsonObject().has("functionResponse"));
                        var data = image.getAsJsonObject("inlineData");
                        assertEquals("image/png", data.get("mimeType").getAsString());
                        assertEquals(PNG, data.get("data").getAsString());
                    }
                    default -> {
                        assertEquals("tool", rows.get(rows.size() - 2).getAsJsonObject().get("role").getAsString());
                        assertEquals("image_url", image.get("type").getAsString());
                        assertEquals("data:image/png;base64," + PNG, image.getAsJsonObject("image_url").get("url").getAsString());
                    }
                }
                assertTrue(raw.contains("observation"));
                assertEquals(raw.indexOf(PNG), raw.lastIndexOf(PNG));
                assertEquals(original, new Gson().toJson(messages));
                client.complete("sys", messages, List.of());
                assertEquals(plain, captured.body.get());
                client.completeSummary("sys", messages);
                assertFalse(captured.body.get().contains(PNG));
                assertFalse(captured.body.get().contains(CAPTION));
            }
            assertEquals("{}", new Gson().toJson(IMAGE));
            assertFalse(IMAGE.toString().contains(CAPTION));
            assertTrue(logs.stream().noneMatch(log -> log.contains(CAPTION) || log.contains(PNG)));
            int tokens = ConversationWindow.estimateTokens(messages, "sys", List.of()) + ModelImages.estimateTokens(IMAGE);
            assertTrue(logs.stream().anyMatch(log -> log.contains("estimated_input_tokens=" + tokens + " ")));
        }
    }

    @Test
    public void rejectsInvalidAndOversizedFramesBeforeSending() throws Exception {
        var sent = new AtomicInteger();
        try (var server = new LocalHttpStub("/", exchange -> {
            sent.incrementAndGet();
            return "unexpected".getBytes(StandardCharsets.UTF_8);
        })) {
            var client = client(AgentProvider.OPENAI, server, true, new ChatCompletions());
            for (var invalid : List.of(new ModelImage(new byte[10], CAPTION),
                    new ModelImage(new byte[5 * 1024 * 1024], CAPTION), new ModelImage(IMAGE.getPng(), ""))) {
                assertEquals(Integer.MAX_VALUE, ModelImages.estimateTokens(invalid));
                assertThrows(AgentException.class, () -> client.complete("sys", history(), List.of(), invalid));
            }
            int reserved = ModelImages.estimateTokens(IMAGE);
            assertTrue(reserved > ConversationWindow.estimateTokens(CAPTION));
            int remaining = client.inputBudget() - ConversationWindow.estimateTokens(history(), null, List.of());
            String tight = "图".repeat(remaining - reserved + 1);
            assertThrows(AgentException.class, () -> client.complete(tight, history(), List.of(), IMAGE));
            assertEquals(0, sent.get());
        }
    }

    private static CatalogQueryModelClient client(AgentProvider provider, LocalHttpStub stub,
                                                   boolean enabled, ChatCompletions http) {
        var slot = AgentCatalogDocuments.slot("key", stub.baseUrl(), "custom", false, false, enabled);
        return new CatalogQueryModelClient(AgentCatalogDocuments.of(
                provider.id(), Map.of(provider, slot), false, false, 0L), http);
    }

    private static List<ChatMessage> history() {
        var user = new ChatMessage();
        user.setRole("user");
        user.setContent("request");
        var assistant = new ChatMessage();
        assistant.setRole("assistant");
        var call = new ToolCall();
        call.setId("call-1");
        call.setName("inspect");
        assistant.setToolCalls(List.of(call));
        var result = new ChatMessage();
        result.setRole("tool");
        result.setName("inspect");
        result.setContent("observation");
        result.setToolCallId("call-1");
        return List.of(user, assistant, result);
    }
}
