package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Project occupied slots only. No stack payload or custom name crosses the observation boundary. */
public final class LoadoutView {
    private LoadoutView() {}

    @Data
    public static final class Stack {
        @InfoParam(ParamTag.TYPE)
        private final String itemId;
        @InfoParam(ParamTag.QUANTITY)
        private final Integer count;
        @InfoParam(ParamTag.DURABILITY)
        private final Integer durabilityRemaining;
    }

    @Data
    public static final class Slot {
        @InfoParam(ParamTag.POSITION)
        private final Integer slot;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack stack;
    }

    @Data
    public static final class Inventory {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.CAPACITY)
        private final Integer capacity;
        @InfoParam(ParamTag.CURRENT)
        private final Integer selectedHotbarIndex;
        @InfoParam(ParamTag.COLLECTION)
        private final List<Slot> occupied;
        /** Slots marked relevant by the loadout owner for handling; empty when none are marked. */
        @InfoParam(ParamTag.COLLECTION)
        private final List<Slot> relevantHandling;
    }

    @Data
    public static final class Equipment {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.CURRENT)
        private final Integer hotbarSlot;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack mainHand;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack offhand;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack head;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack chest;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack legs;
        @InfoParam(ParamTag.SUBJECT)
        private final Stack feet;
    }
}
