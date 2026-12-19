package mcbot.platform.api.entity.entitySet.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.spatial.SpatialClustering;

/** Configuration for {@link mcbot.platform.api.entity.entitySet.EntitySetTracker} and bootstrap clustering limits. */
@Data
@AllArgsConstructor
public class EntitySetTrackingParam implements BasicParam {
    @InfoParam({ParamTag.DISTANCE, ParamTag.CONSTRAINT})
    double epsJoin;
    @InfoParam({ParamTag.DISTANCE, ParamTag.CONSTRAINT})
    double epsLeave;
    @InfoParam(ParamTag.CONSTRAINT)
    double dampingAlpha;
    @InfoParam(ParamTag.DIRECTION)
    double velocityMinForDirection;
    @InfoParam(ParamTag.INTERVAL)
    int reclusterIntervalTicks;
    @InfoParam(ParamTag.CONSTRAINT)
    int maxPointsPerGroup;
    @InfoParam(ParamTag.CONSTRAINT)
    double minGroupGap;
    @InfoParam(ParamTag.CONSTRAINT)
    double minGroupGain;
    @InfoParam(ParamTag.CONSTRAINT)
    double minPointGain;

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public void validate() {
        if (!Double.isFinite(epsJoin) || epsJoin < 0)
            throw new IllegalArgumentException("epsJoin must be finite and >= 0");
        if (!Double.isFinite(epsLeave) || epsLeave <= epsJoin)
            throw new IllegalArgumentException("epsLeave must be finite and > epsJoin");
        if (!Double.isFinite(dampingAlpha) || dampingAlpha <= 0 || dampingAlpha > 1)
            throw new IllegalArgumentException("dampingAlpha must be in (0, 1]");
        if (!Double.isFinite(velocityMinForDirection) || velocityMinForDirection < 0)
            throw new IllegalArgumentException("velocityMinForDirection must be finite and >= 0");
        if (reclusterIntervalTicks < 1)
            throw new IllegalArgumentException("reclusterIntervalTicks must be >= 1");
        EntitySetTrackingDefaults.adaptiveLimits(maxPointsPerGroup, minGroupGap, minGroupGain, minPointGain);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public SpatialClustering.AdaptiveLimits adaptiveLimits() {
        return new SpatialClustering.AdaptiveLimits(maxPointsPerGroup, minGroupGap, minGroupGain, minPointGain);
    }
}