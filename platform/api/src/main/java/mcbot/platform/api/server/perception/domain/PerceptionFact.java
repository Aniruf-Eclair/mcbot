package mcbot.platform.api.server.perception.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.Set;
import lombok.Data;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;

/** Detached facts at event time. Tick uses the server counter, as does the query frame. */
public final class PerceptionFact {
    private PerceptionFact() {}

    @Data
    @InfoEntity({MethodTag.SELF, MethodTag.EVENT})
    public static final class Pose {
        @InfoParam({SUBJECT, REFERENCE}) private final AnirufRef binding;
        @InfoParam(SAMPLE_TICK) private final Long tick;
        @InfoParam({POSITION, EYE}) private final VecCoords eye;
        @InfoParam(YAW) private final Float yaw;
        @InfoParam(PITCH) private final Float pitch;
    }

    @Data
    @InfoEntity({MethodTag.SOUND, MethodTag.EVENT})
    public static final class Sound {
        @InfoParam(SUBJECT) private final Pose pose;
        @InfoParam(TYPE) private final String key;
        @InfoParam(SOURCE) private final EntityRef emitter;
        @InfoParam(POSITION) private final VecCoords position;
        @InfoParam(RANGE) private final Double range;
        @InfoParam(CATEGORY) private final boolean step;
        /** Vanilla SoundSource name when known (ambient, block, hostile, player, ...). */
        @InfoParam({CATEGORY, SOURCE})
        private final String sourceCategory;
    }

    @Data
    @InfoEntity({MethodTag.VITAL, MethodTag.EVENT})
    public static final class Damage {
        @InfoParam(SUBJECT) private final Pose pose;
        @InfoParam(TYPE) private final String cause;
        @InfoParam({HEALTH, DELTA}) private final Float amount;
    }

    @Data
    @InfoEntity({MethodTag.ITEM, MethodTag.EVENT})
    public static final class Item {
        @InfoParam(SUBJECT) private final Pose pose;
        @InfoParam(TYPE) private final String type;
        @InfoParam(QUANTITY) private final Integer count;
        @InfoParam(POSITION) private final VecCoords position;
        @InfoParam(CATEGORY) private final boolean pickup;
        @InfoParam(PARTICIPANT) private final boolean self;
    }

    @Data
    @InfoEntity({MethodTag.BLOCK, MethodTag.EVENT})
    public static final class BlockChange {
        @InfoParam(SUBJECT) private final Pose pose;
        @InfoParam(POSITION) private final Coords position;
        @InfoParam(TYPE) private final String type;
        @InfoParam(CATEGORY) private final boolean placed;
        @InfoParam(PARTICIPANT) private final boolean self;
        /** For a solid-to-air cut only. Known unchanged air in a fully loaded 3x3x3 shell, otherwise null. */
        @InfoParam({AREA, EVIDENCE}) private final Set<Coords> surroundingAir;
    }
}
