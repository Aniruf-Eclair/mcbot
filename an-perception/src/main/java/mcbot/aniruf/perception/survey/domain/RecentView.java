package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import lombok.Data;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Past bearings are relative to the observer at sample time. Never grant a fresh target reference. */
@Data
public final class RecentView {
    @InfoParam(value = ParamTag.CURRENT, unit = InfoUnit.TICK)
    private final Long now;
    @InfoEntity(MethodTag.VISION)
    @InfoParam(ParamTag.PREVIOUS)
    private final List<Sighting> sightings;
    @InfoEntity(MethodTag.CONTACT)
    @InfoParam(ParamTag.PREVIOUS)
    private final SpatialView lastImpressions;

    @Data
    public static final class Sighting {
        @InfoParam(value = ParamTag.SAMPLE_TICK, unit = InfoUnit.TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double distance;
    }
}
