package mcbot.attention.visual.encoding.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral paint input; attention does not read live inventory. */
@Data
public final class VisionLoadoutSnapshot {
    @InfoParam(ParamTag.STATUS)
    private final String gapStatus;
    @InfoParam(ParamTag.REASON)
    private final String gapReason;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.CURRENT)
    private final Integer selectedHotbarSlot;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Slot> hotbar;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Slot> sideLeft;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Slot> sideRight;

    public boolean paintsHud() {
        return gapStatus == null || gapStatus.isBlank();
    }

    @Data
    public static final class Slot {
        @InfoParam(ParamTag.POSITION)
        private final int nativeSlot;
        @InfoParam(ParamTag.TYPE)
        private final String itemId;
        @InfoParam(ParamTag.QUANTITY)
        private final int count;
        @InfoParam(ParamTag.SUBJECT)
        private final String shortLabel;
        @InfoParam(ParamTag.EVIDENCE)
        private final int[] iconArgb;
    }
}