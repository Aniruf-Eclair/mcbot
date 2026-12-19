package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;
import org.junit.Test;

public class AgentPublicChatTest extends AgentTest {
    @Test
    public void diagnosticsUseOnlyTheResolvedIdCategoryAndStatus() {
        var warnings = new ArrayList<String>();
        var error = AgentException.providerHttp(402);
        assertEquals(AgentException.PROVIDER_HTTP, error.getCode());
        String text = AgentPublicChat.failureMessage(AgentProvider.DS, error, warnings::add);
        assertEquals("Agent public chat failed (provider=ds, reason=INSUFFICIENT_BALANCE, http_status=402)",
                warnings.get(0));
        assertTrue(text.contains("DeepSeek 账户余额不足"));
        assertTrue(text.contains("HTTP 402"));
    }

    @Test
    public void protectedContextOverflowUsesPublicNotice() {
        var warnings = new ArrayList<String>();
        var error = AgentException.protectedContextOverflow();
        String text = AgentPublicChat.failureMessage(AgentProvider.DS, error, warnings::add);
        assertTrue(text.contains("超过模型输入容量"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void transportTimeoutAndUnrelatedErrorsNeverExposeMessagesOrCauses() {
        checkFailure(AgentException.providerNetwork(new HttpTimeoutException("PRIVATE")), "TIMEOUT", "超时");
        checkFailure(AgentException.providerNetwork(new IOException("PRIVATE")), "NETWORK", "网络");
        checkFailure(new IOException("PRIVATE"), "UNKNOWN", "稍后重试");
        checkFailure(AgentException.invalidArgument("Provider HTTP 402", new IOException("PRIVATE")),
                "UNKNOWN", "稍后重试");
    }

    private static void checkFailure(Exception error, String reason, String hint) {
        var warnings = new ArrayList<String>();
        String text = AgentPublicChat.failureMessage(AgentProvider.BAILIAN, error, warnings::add);
        assertEquals("Agent public chat failed (provider=bailian, reason=" + reason + ")", warnings.get(0));
        assertTrue(text.contains(hint));
        assertFalse(text.contains("PRIVATE"));
        assertFalse(text.contains("402"));
    }
}
