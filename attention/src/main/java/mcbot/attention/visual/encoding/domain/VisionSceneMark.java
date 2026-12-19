package mcbot.attention.visual.encoding.domain;
import lombok.Data;import lombok.EqualsAndHashCode;import mcbot.common.aniruf.AnirufResult;import mcbot.common.domain.VecCoords;import mcbot.common.information.annotation.InfoParam;import mcbot.common.information.enums.ParamTag;
@Data @EqualsAndHashCode(callSuper = true)
public final class VisionSceneMark extends AnirufResult {
@InfoParam(ParamTag.REFERENCE) private final int number;
@InfoParam(ParamTag.POSITION) private final int pixelX;
@InfoParam(ParamTag.POSITION) private final int pixelY;
@InfoParam(ParamTag.THREAT) private final boolean threat;
@InfoParam(ParamTag.TYPE) private final String chineseType;
@InfoParam(ParamTag.POSITION) private final VecCoords centerWorld;
@InfoParam(ParamTag.VELOCITY) private final VecCoords velocityWorld;
@InfoParam(ParamTag.VISIBILITY) private final int visiblePixels;
@InfoParam(ParamTag.STATUS) private final boolean highAttention;
}