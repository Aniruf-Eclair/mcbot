package mcbot.aniruf.perception.events.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;

/** Newest first. Events describe earlier observations, not current terrain, visibility or walkability. */
@Data
@EqualsAndHashCode(callSuper = true)
@InfoEntity({MethodTag.EVENT, MethodTag.MEMORY})
public final class RecentEventsResult extends AnirufResult {
    @InfoParam(SAMPLE_TICK) private final Long sampleTick;
    @InfoParam(COLLECTION) private final List<Sound> sounds;
    @InfoParam(COLLECTION) private final List<Damage> damage;
    @InfoParam(COLLECTION) private final List<Item> items;
    @InfoParam(COLLECTION) private final List<Block> blocks;
    @InfoParam(COLLECTION) private final List<Opening> openings;
    @InfoParam(COLLECTION) private final List<Structure> structures;
    @InfoParam(TRUNCATED) private final boolean truncated;

    @Data
    @InfoEntity({MethodTag.SOUND, MethodTag.MEMORY})
    public static final class Sound {
        @InfoParam(TYPE) private final String kind;
        @InfoParam(DIRECTION) private final RelativeDirection direction;
        @InfoParam(DISTANCE) private final Integer distance;
        @InfoParam(QUANTITY) private final Integer count;
        @InfoParam(TIMESTAMP) private final Long firstTick;
        @InfoParam(SAMPLE_TICK) private final Long tick;
        @InfoParam(DURATION) private final Long ageTicks;
    }

    @Data
    @InfoEntity({MethodTag.VITAL, MethodTag.MEMORY})
    public static final class Damage {
        @InfoParam(TYPE) private final String cause;
        @InfoParam({HEALTH, DELTA}) private final Float amount;
        @InfoParam(SAMPLE_TICK) private final Long tick;
    }

    @Data
    @InfoEntity({MethodTag.ITEM, MethodTag.MEMORY})
    public static final class Item {
        @InfoParam(TYPE) private final String type;
        @InfoParam(QUANTITY) private final Integer count;
        @InfoParam(DIRECTION) private final RelativeDirection direction;
        @InfoParam(CATEGORY) private final boolean pickup;
        @InfoParam(PARTICIPANT) private final boolean self;
        @InfoParam(SAMPLE_TICK) private final Long tick;
    }

    @Data
    @InfoEntity({MethodTag.BLOCK, MethodTag.MEMORY})
    public static final class Block {
        @InfoParam(POSITION) private final Coords position;
        @InfoParam(TYPE) private final String type;
        @InfoParam(CATEGORY) private final boolean placed;
        @InfoParam(PARTICIPANT) private final boolean self;
        @InfoParam(SAMPLE_TICK) private final Long tick;
    }

    /** Adjacent air cells newly connected through a mined block in its local 3x3x3 neighborhood. */
    @Data
    @InfoEntity({MethodTag.TERRAIN, MethodTag.DESTRUCTION, MethodTag.MEMORY})
    public static final class Opening {
        @InfoParam(POSITION) private final Coords cut;
        @InfoParam(ORIGIN) private final Coords firstAir;
        @InfoParam(DESTINATION) private final Coords secondAir;
        @InfoParam(SAMPLE_TICK) private final Long tick;
    }

    @Data
    @InfoEntity({MethodTag.STRUCTURE, MethodTag.MEMORY})
    public static final class Structure {
        @InfoParam(POSITION) private final Coords min;
        @InfoParam(POSITION) private final Coords max;
        @InfoParam(QUANTITY) private final Integer observedBlocks;
        @InfoParam(SAMPLE_TICK) private final Long latestTick;
    }
}
