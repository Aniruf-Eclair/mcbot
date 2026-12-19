package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/**
 * Frame-local number at a visible pixel (top-left origin). Velocity is measured world-space
 * displacement in blocks per client tick. Arrows indicate direction only, never a destination.
 */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionCaptureMark extends AnirufResult {
    @InfoParam(ParamTag.REFERENCE)
    private final Integer number;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
    @InfoParam(ParamTag.TYPE)
    private final String typeKey;
    /** Trusted Chinese localization of the registry type, never an entity display name. */
    @InfoParam(ParamTag.TYPE)
    private transient String chineseType;
    @InfoParam(ParamTag.POSITION)
    private final Integer pixelX;
    @InfoParam(ParamTag.POSITION)
    private final Integer pixelY;
    @InfoParam({ParamTag.VELOCITY, ParamTag.CURRENT})
    private final VecCoords velocity;
    /** Before overlays. Null for depth-only approximations without verified pixel ownership. */
    @InfoParam({ParamTag.VISIBILITY, ParamTag.QUANTITY})
    private Integer visiblePixels;
    /** Server-observed intent toward the camera entity. Null means unknown. */
    @InfoParam({ParamTag.THREAT, ParamTag.CURRENT})
    private Boolean threat;
    /** Interpolated bounds in world space, only for validating the current pixel evidence. */
    @InfoParam({ParamTag.POSITION, ParamTag.ENTITY_ORIGIN})
    private transient VecCoords renderedOrigin;
    @InfoParam(ParamTag.POSITION)
    private transient VecCoords renderedCenter;
}
