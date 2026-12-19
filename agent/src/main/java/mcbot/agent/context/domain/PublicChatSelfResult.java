package mcbot.agent.context.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;

/** One public exchange's detached body snapshot. No player identifiers or world handles. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class PublicChatSelfResult extends AnirufResult {
    private final PublicChatBinding status;
    private String name;
    private String dimension;
    private VecCoords position;
    private Long sampleTick;
}
