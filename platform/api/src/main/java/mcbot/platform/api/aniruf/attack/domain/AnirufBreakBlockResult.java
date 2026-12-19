package mcbot.platform.api.aniruf.attack.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of one {@link mcbot.platform.api.aniruf.attack.AnirufAttackAccess#breakBlock} server step. */
@Data
public class AnirufBreakBlockResult extends AnirufResult {
    /** {@code true} while destruction is in progress but the block is not gone yet. */
    @InfoParam(ParamTag.STATUS)
    boolean digging;
    /** {@code true} when the block cell is air (or otherwise fully removed) after this step. */
    @InfoParam(ParamTag.STATUS)
    boolean destroyed;
    /**
     * Optional normalized destroy progress hint in {@code [0, 1]} when the loader exposes it; {@code null} if unknown.
     */
    @InfoParam(ParamTag.PROGRESS)
    Float destroyProgress;
}