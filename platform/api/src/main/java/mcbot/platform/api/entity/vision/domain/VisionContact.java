package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Detached native facts. An unobstructed centre ray alone does not certify a visual hit. */
@Data
public final class VisionContact {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
    @InfoParam({ParamTag.POSITION, ParamTag.BOUNDING_BOX_CENTER})
    private final VecCoords center;
    @InfoParam(value = ParamTag.VELOCITY, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK_PER_TICK)
    private VecCoords velocity;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final boolean blocked;
    @InfoParam(ParamTag.VISIBILITY)
    private final boolean peripheral;
    @InfoParam(ParamTag.VISIBILITY)
    private final boolean central;
    /** Only for a confirmed centre or peripheral visual hit. */
    @InfoParam(ParamTag.TYPE)
    private String type;
    @InfoParam({ParamTag.THREAT, ParamTag.TARGET})
    private Boolean targetingObserver;
    @InfoParam(ParamTag.STATUS)
    private String activity;
    @InfoParam({ParamTag.STATUS, ParamTag.EVIDENCE})
    private VisionCombat combat;
}
