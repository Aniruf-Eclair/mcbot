package mcbot.platform.api.server;

import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Server-thread output only. Neither channel publishes an incoming player chat event. */
public interface ServerChatOutput {
    /** Resolve the currently bound companion at delivery time. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    void companion(@InfoParam(ParamTag.DETAIL) String text);

    /** Broadcast a normal system notice without attributing it to a player. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    void system(@InfoParam(ParamTag.DETAIL) String text);

    /** Replace the viewer's optional chat HUD line. Empty text clears it. Never adds a chat entry. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    default void status(@InfoParam(ParamTag.TARGET) UUID viewer, @InfoParam(ParamTag.DETAIL) String text) {}
}
