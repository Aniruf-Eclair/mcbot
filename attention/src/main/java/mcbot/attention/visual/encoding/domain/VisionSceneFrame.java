package mcbot.attention.visual.encoding.domain;
import java.util.List;import lombok.Data;import lombok.EqualsAndHashCode;import mcbot.attention.visual.encoding.VisionLayoutKind;import mcbot.common.aniruf.AnirufResult;import mcbot.common.domain.VecCoords;import mcbot.common.information.annotation.InfoParam;import mcbot.common.information.enums.ParamTag;
@Data @EqualsAndHashCode(callSuper = true)
public final class VisionSceneFrame extends AnirufResult {
@InfoParam(ParamTag.SAMPLE_TICK) private final long clientTick;
@InfoParam(ParamTag.ORIENTATION) private final float yawDegrees;
@InfoParam(ParamTag.ORIENTATION) private final float pitchDegrees;
@InfoParam(ParamTag.POSITION) private final VecCoords eyeWorld;
@InfoParam(ParamTag.ORIENTATION) private final VecCoords viewUnitWorld;
@InfoParam(ParamTag.METADATA) private final float[] worldToClip;
@InfoParam(ParamTag.COLLECTION) private final List<VisionSceneMark> marks;
@InfoParam(ParamTag.COLLECTION) private final List<VisionSceneGroup> groups;
@InfoParam(ParamTag.STATUS) private final VisionLayoutKind layout;
@InfoParam(ParamTag.EVIDENCE) private final VisionLoadoutSnapshot loadout;
}