package mcbot.agent.tool.domain;

import lombok.AccessLevel;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.common.basic.BasicParam;

/** Per-request policy. Changing chat or direct access does not require re-registration. */
@Data
@RequiredArgsConstructor
public final class ToolPolicyParam implements BasicParam {
    private final boolean chat;
    private final boolean direct;
    private final boolean smartChat;
    @Setter(AccessLevel.NONE) private boolean observationOnly;
    private ObservationDeliveryRollback observationDeliveryRollback = ObservationDeliveryRollback.NONE;

    public ToolPolicyParam(boolean chat, boolean direct, boolean smartChat, boolean observationOnly) {
        this(chat, direct, smartChat);
        this.observationOnly = observationOnly;
    }
}
