package mcbot.aniruf.navigation.terrain.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Horizontal square and vertical feet range around the initial pose, in blocks. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
public final class NavigationBounds {
    @InfoParam(ParamTag.RANGE)
    private final Integer radius;
    @InfoParam(ParamTag.RANGE)
    private final Integer verticalRadius;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxDrop;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxExpanded;
    /** Require support for independent horizontal drift and thrust along a walking edge. */
    @InfoParam(ParamTag.CONSTRAINT)
    @Setter(AccessLevel.NONE)
    private boolean requireWalkEnvelope;
}
