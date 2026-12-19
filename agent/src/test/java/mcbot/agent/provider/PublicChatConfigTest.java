package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.agent.context.constant.ChatConfigKeys.*;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.AgentHost;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.agent.runtime.AgentPublicChat;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicChatConfigTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void nextQuestionReloadsSettingsButQueuedSummaryKeepsItsOriginalBudget() throws Exception {
        verifySummaryBudget(AgentProvider.DS);
        verifySummaryBudget(AgentProvider.BAILIAN);
    }

    private void verifySummaryBudget(AgentProvider provider) throws Exception {
        var directory = temporary.newFolder().toPath();
        var mapper = new ChatConfigMapper(directory);
        var replies = new LinkedBlockingQueue<String>();
        var summaries = new LinkedBlockingQueue<JsonObject>();
        var questions = new AtomicInteger();
        try (var stub = new LocalHttpStub("/", exchange -> {
            var capture = new LocalHttpStub.CapturedRequest();
            capture.record(exchange);
            var request = JsonParser.parseString(capture.body.get()).getAsJsonObject();
            if (request.has("max_tokens")) {
                summaries.add(request);
                return """
                        {"choices":[{"message":{"content":"{\\"summary\\":\\"summary\\",\\"items\\":[]}"}}]}""".getBytes(UTF_8);
            }
            // Both changes happen while a public HTTP request is still in flight.
            var changes = questions.incrementAndGet() == 1
                    ? Map.of(TRIGGER_PERCENT, 2, TARGET_PERCENT, 1, PROTECTED_TURNS, 4,
                            MIN_BATCH, 2, MAX_SUMMARY_TOKENS, 1200)
                    : Map.of(MAX_SUMMARY_TOKENS, 512);
            mapper.save(mapper.load(), changes, () -> true);
            return """
                    {"choices":[{"message":{"content":"<message>收到</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(directory, temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replies::add, replies::add)) {
            host.catalog().save(AgentCatalogDocuments.of(provider.id(), Map.of(provider,
                    AgentCatalogDocuments.slot("fixture", stub.baseUrl(), "model", false, false)), false, true, 0L));
            mapper.save(mapper.load(), Map.of(MIN_BATCH, 50, MAX_SUMMARY_TOKENS, 256), host::isActive);
            for (int i = 0; i < 25; i++) {
                for (var role : List.of("user", "assistant")) {
                    var text = role.equals("user") ? "<Dev> line-" + i : "文".repeat(220);
                    host.workspace().transcript().appendPublic(
                            new Message(UUID.randomUUID().toString(), role, List.of(new TextBlock(text))));
                }
            }
            chat.submit("Alice", "first");
            chat.submit("Bob", "second");
            assertEquals("收到", replies.poll(10, TimeUnit.SECONDS));
            assertEquals("收到", replies.poll(10, TimeUnit.SECONDS));
            assertEquals(2, questions.get());
            assertEquals(512, host.chatConfig().value(MAX_SUMMARY_TOKENS));
            var summary = summaries.poll(10, TimeUnit.SECONDS);
            assertNotNull(summary);
            assertEquals(1200, summary.get("max_tokens").getAsInt());
            assertFalse(summary.has("tools"));
            var messages = summary.getAsJsonArray("messages");
            assertEquals(2, messages.size());
            var first = messages.get(0).getAsJsonObject();
            assertEquals("system", first.get("role").getAsString());
            String system = first.get("content").getAsString();
            assertTrue(system.startsWith("为 Minecraft 多人公屏整理本段独立记忆"));
            assertTrue(system.contains("最多 1200 tokens"));
            for (String excluded : List.of("大肥鱼", "当前是 Minecraft 多人公屏", "current_message",
                    "<message>", "run_command", "<wake>", "开发服", "{{", "text: |-")) {
                assertFalse(system.contains(excluded));
            }
            var payload = messages.get(1).getAsJsonObject().get("content").getAsString();
            assertTrue(payload.contains("line-21"));
            assertFalse(payload.contains("line-22"));
        }
    }
}
