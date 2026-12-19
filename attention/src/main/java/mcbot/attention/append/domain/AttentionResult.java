package mcbot.attention.append.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;

/** Display only. Ranks in this note are one-based and refer to the displayed lists. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class AttentionResult extends AnirufResult {
    @InfoParam(SUMMARY)
    private Column proximity;
    @InfoParam(SUMMARY)
    private Column visionEntities;
    @InfoParam(SUMMARY)
    private Column visionBlocks;
    @InfoEntity(MethodTag.MEMORY)
    @InfoParam({EVIDENCE, PREVIOUS})
    private PreviousObservation previousObservation;

    @Data
    public static final class Column {
        @InfoParam(QUANTITY)
        private final Integer hiddenRepeats;
        @InfoParam({THREAT, PRIORITY})
        private final List<Integer> threat;
        @InfoParam({TARGET, PRIORITY})
        private final List<Integer> intent;
        @InfoParam({DISTANCE, DELTA})
        private final List<Integer> approach;
        @InfoParam({VISIBILITY, PRIORITY})
        private final List<Integer> firstSeen;
        @InfoParam({TYPE, DELTA})
        private final List<Integer> blockChange;
    }

    @Data
    public static final class PreviousObservation {
        @InfoParam(SUBJECT)
        private final String subject;
        @InfoParam(SOURCE)
        private final String channel;
        @InfoParam(value = DURATION, unit = InfoUnit.TICK)
        private final Long ageTicks;
        @InfoParam(TYPE)
        private final String type;
        @InfoParam(DIRECTION)
        private final String direction;
        @InfoParam(value = DISTANCE, unit = InfoUnit.BLOCK)
        private final Double distance;
        @InfoParam({THREAT, PREVIOUS})
        private final Boolean wasThreat;
    }
}
