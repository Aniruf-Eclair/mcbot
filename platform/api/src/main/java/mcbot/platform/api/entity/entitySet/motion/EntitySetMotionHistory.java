package mcbot.platform.api.entity.entitySet.motion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.motion.constant.EntitySetMotionDefaults;

/**
 * Per-consumer mutable store of smoothed set centers keyed by stable track id ({@link
 * mcbot.platform.api.entity.entitySet.domain.EntitySet#index}).
 */
public final class EntitySetMotionHistory {
    @InfoParam(ParamTag.CAPACITY)
    private final int capacity;
    @InfoParam(ParamTag.COLLECTION)
    private final Map<Integer, Ring> rings = new HashMap<>();

    public EntitySetMotionHistory() {
        this(EntitySetMotionDefaults.HISTORY_WINDOW_TICKS);
    }

    public EntitySetMotionHistory(@InfoParam(ParamTag.CAPACITY) int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1");
        this.capacity = capacity;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public void record(int trackId, @InfoParam(ParamTag.POSITION) VecCoords center) {
        rings.computeIfAbsent(trackId, ignored -> new Ring(capacity)).append(center);
    }

    /** Oldest-first center samples for {@code trackId}; empty when unknown or no data. */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public List<VecCoords> centers(int trackId) {
        Ring ring = rings.get(trackId);
        return ring == null ? List.of() : ring.snapshot();
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public int capacity() {
        return capacity;
    }

    private static final class Ring {
        @InfoParam(ParamTag.POSITION)
        private final VecCoords[] buffer;
        private int size;
        @InfoParam(ParamTag.POSITION)
        private int head;

        Ring(@InfoParam(ParamTag.CAPACITY) int capacity) {
            buffer = new VecCoords[capacity];
        }

        @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
        void append(@InfoParam(ParamTag.POSITION) VecCoords center) {
            buffer[head] = center;
            head = (head + 1) % buffer.length;
            if (size < buffer.length) size++;
        }

        @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
        List<VecCoords> snapshot() {
            if (size == 0) return List.of();
            var out = new ArrayList<VecCoords>(size);
            int start = size < buffer.length ? 0 : head;
            for (int i = 0; i < size; i++) {
                int index = (start + i) % buffer.length;
                out.add(buffer[index]);
            }
            return Collections.unmodifiableList(out);
        }
    }
}