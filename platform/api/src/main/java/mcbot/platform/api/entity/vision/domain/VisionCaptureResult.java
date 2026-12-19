package mcbot.platform.api.entity.vision.domain;

import java.awt.Rectangle;
import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** One client frame. Marks are sampled from visible surfaces, not an exhaustive entity scan. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionCaptureResult extends AnirufResult {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef observer;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long clientGameTime;
    @InfoParam({ParamTag.POSITION, ParamTag.EYE})
    private final VecCoords eye;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.YAW})
    private final Float yaw;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.PITCH})
    private final Float pitch;
    @InfoParam(ParamTag.METADATA)
    private final Integer width;
    @InfoParam(ParamTag.METADATA)
    private final Integer height;
    @ToString.Exclude
    @InfoParam(ParamTag.EVIDENCE)
    private final byte[] png;
    @ToString.Exclude
    @InfoParam(ParamTag.EVIDENCE)
    private transient byte[] referencePng;
    @InfoParam({ParamTag.COLLECTION, ParamTag.VISIBILITY})
    private final List<VisionCaptureMark> marks;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    /** Time of the independent server-side intent check, not the image timestamp. */
    @InfoParam({ParamTag.SAMPLE_TICK, ParamTag.THREAT})
    private Long threatGameTime;
    /** Column-major camera-relative world to clip transform for this frame only. */
    @InfoParam(ParamTag.METADATA)
    private transient float[] worldToClip;
    /** Null for the original numbered overlay. Unlabelled marks remain raw facts. */
    @InfoParam(ParamTag.VISIBILITY)
    private transient Map<Integer, Rectangle> labelBounds;
}
