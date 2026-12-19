package mcbot.forge.server;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.log.broadcast.domain.PublicLogOptions;
import mcbot.platform.console.Console;
import mcbot.platform.console.ConsoleCommands;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.OutgoingChatMessage;
import org.junit.Test;

public class ForgeServerChatOutputTest {
    @Test
    public void agentNoticeSwitchNeverMutesUnboundCompanionSpeechOrOtherSystemMessages() {
        var sent = new ArrayList<String>();
        Console.install(new ConsoleCommands() {
            public ConsoleCommandResult run(ConsoleCommandParam param) { throw new AssertionError(); }
            public ConsoleCommandResult warn(ConsoleMessageParam param) { throw new AssertionError(); }
            public ConsoleCommandResult error(ConsoleMessageParam param) { throw new AssertionError(); }
            public ConsoleCommandResult log(ConsoleMessageParam param) {
                sent.add(param.getMessage());
                return ConsoleCommandResult.ok(List.of(param.getMessage()), true);
            }
        });
        try {
            PublicLogSettings.reset();
            ForgeServerChatOutput.broadcast("notice", true);
            ForgeServerChatOutput.broadcast("speech", false);
            Console.log(new ConsoleMessageParam("other"));
            PublicLogSettings.update(new PublicLogOptions(false, true, false, true));
            ForgeServerChatOutput.broadcast("notice", true);
            ForgeServerChatOutput.broadcast("speech", false);
            PublicLogSettings.update(new PublicLogOptions(true, false, true, false));
            ForgeServerChatOutput.broadcast("notice", true);
            assertEquals(List.of("speech", "other", "notice", "speech"), sent);
        } finally {
            Console.clear();
            PublicLogSettings.reset();
        }
    }

    @Test
    public void vanillaChatUsesTheCurrentNameAndKeepsTheBodyLiteral() {
        var display = Component.literal("First");
        var renamed = Component.literal("伙伴");
        var chat = new ChatType(ChatType.DEFAULT_CHAT_DECORATION, ChatType.DEFAULT_CHAT_DECORATION);
        var body = Component.literal("/help");
        var first = chat.bind(ForgeServerChatOutput.speakerName(null, display));
        assertEquals("<First> /help", first.decorate(body).getString());
        var next = chat.bind(ForgeServerChatOutput.speakerName(renamed, display));
        assertSame(renamed, next.name());
        assertEquals("<伙伴> /help", next.decorate(body).getString());
        assertSame(display, ForgeServerChatOutput.speakerName(Component.literal(" "), display));
    }

    @Test
    public void normalPacketHasTheBoundPlayerIdentityAndNoFabricatedSignature() {
        UUID companion = UUID.randomUUID();
        String line = "a".repeat(SharedConstants.MAX_CHAT_LENGTH);
        var message = ForgeServerChatOutput.message(companion, line, true);
        assertEquals(companion, message.sender());
        assertEquals(line, message.signedContent());
        assertFalse(message.hasSignature());
        assertTrue(OutgoingChatMessage.create(message) instanceof OutgoingChatMessage.Player);
    }

    @Test
    public void secureOrLongMessagesUseVanillaDisguisedChatWithoutTruncatingSurrogatePairs() {
        UUID companion = UUID.randomUUID();
        var secure = ForgeServerChatOutput.message(companion, "你好", false);
        assertTrue(OutgoingChatMessage.create(secure) instanceof OutgoingChatMessage.Disguised);
        String line = "🐟".repeat(SharedConstants.MAX_CHAT_LENGTH);
        var longMessage = ForgeServerChatOutput.message(companion, line, true);
        var outgoing = OutgoingChatMessage.create(longMessage);
        assertTrue(outgoing instanceof OutgoingChatMessage.Disguised);
        assertEquals(line, outgoing.content().getString());
    }
}
