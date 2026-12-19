package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;

/** Detached central observations for internal subscribers. */
@Data
public final class PassiveFrame {
    @InfoParam(ParamTag.REFERENCE)
    private final AnirufRef binding;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
    @InfoParam(ParamTag.TIMESTAMP)
    private final Long worldTick;
    @InfoParam(ParamTag.EYE)
    private final VecCoords eye;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<Contact> contacts;

    @Data
    public static final class Contact {
        @InfoParam(ParamTag.REFERENCE)
        private final EntityRef entity;
        @InfoParam(ParamTag.TYPE)
        private final String type;
        @InfoParam(ParamTag.POSITION)
        private final VecCoords position;
        @InfoParam(ParamTag.THREAT)
        private final Boolean hostile;
        @InfoParam(ParamTag.THREAT)
        private final ThreatResult.Assessment assessment;
        @InfoParam(ParamTag.PRIORITY)
        private final Integer vigilance;
        @InfoParam(ParamTag.THREAT)
        private final ThreatObservationMode observationMode;
    }
}
