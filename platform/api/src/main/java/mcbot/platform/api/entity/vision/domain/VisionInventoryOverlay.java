package mcbot.platform.api.entity.vision.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Detached partner loadout for vision encoding; icons filled on the render thread, paint consumes pixels only. */
@Data
public final class VisionInventoryOverlay {
    @InfoParam(ParamTag.STATUS)
    private final String gapStatus;
    @InfoParam(ParamTag.REASON)
    private final String gapReason;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.CURRENT)
    private final Integer selectedHotbarSlot;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Entry> hotbar;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Entry> mainOccupied;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Entry> sideLeft;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Entry> sideRight;

    public boolean paintsHud() {
        return gapStatus == null || gapStatus.isBlank();
    }

    @Data
    public static final class Entry {
        @InfoParam(ParamTag.POSITION)
        private final int nativeSlot;
        @InfoParam(ParamTag.TYPE)
        private final String itemId;
        @InfoParam(ParamTag.QUANTITY)
        private final int count;
        @InfoParam(ParamTag.SUBJECT)
        private final String shortLabel;
        /** 16×16 packed ARGB; null when icon unavailable. */
        @InfoParam(ParamTag.EVIDENCE)
        private int[] iconArgb;

        public Entry(int nativeSlot, String itemId, int count, String shortLabel) {
            this.nativeSlot = nativeSlot;
            this.itemId = itemId;
            this.count = count;
            this.shortLabel = shortLabel;
        }
    }
}