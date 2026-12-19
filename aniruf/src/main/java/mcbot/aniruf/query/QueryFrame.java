package mcbot.aniruf.query;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.exception.QueryBudgetException;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.server.ServerIdleWindow;

/** One binding and one server tick. The cache never spans ticks, even for a deferred request. */
public final class QueryFrame {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final AnirufRef self;
    @InfoParam(ParamTag.TIMESTAMP)
    private final long tick;
    private final Thread owner = Thread.currentThread();
    private final ServerIdleWindow window;
    private final Map<Class<?>, Map<Object, Object>> samples = new HashMap<>();
    private final int lightReserve;
    @InfoParam(ParamTag.CONSTRAINT)
    private final int maxRead;
    @InfoParam(ParamTag.CONSTRAINT)
    private int budget;
    private int slice;
    @InfoParam(ParamTag.STATUS)
    private int used;
    @InfoParam(ParamTag.STATUS)
    private boolean active;

    QueryFrame(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.TIMESTAMP) long tick, @InfoParam(ParamTag.CONSTRAINT) int budget,
            @InfoParam(ParamTag.CONSTRAINT) ServerIdleWindow window) {
        this.self = self;
        this.tick = tick;
        this.budget = budget;
        this.window = window;
        this.lightReserve = Math.min(budget / 4, QueryLimits.PENDING);
        this.maxRead = budget - lightReserve;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public AnirufRef self() { return self; }
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public long tick() { return tick; }
    /** Maximum indivisible read on a fresh tick, independent of other requests' progress. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public int maxRead() { return maxRead; }

    /** A window may close between any two native operations. Never retain a partial read. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public void checkTime() {
        checkActive();
        if (window != null && !window.hasTime()) throw new QueryBudgetException();
    }

    /**
     * Reuse an immutable sample. Include the operation and all effective arguments in a stable key.
     * Never expose a shared mutable platform DTO in a result. Copy or project it before returning.
     */
    @InfoMethod(MethodTag.OBSERVATION)
    public <T> T read(Class<T> type, Object key, Supplier<T> reader) {
        return read(type, key, 0, reader);
    }

    /**
     * Price an indivisible native operation only on a cache miss. One call consumes one slice unit
     * and its full estimated cost from the tick budget. Leave room for subsequent light queries.
     * Retry a slice that cannot fit the remaining budget. Reject a read that could never fit.
     * Read expensive inputs before advancing a cursor.
     */
    @InfoMethod(MethodTag.OBSERVATION)
    public <T> T read(Class<T> type, Object key, int units, Supplier<T> reader) {
        checkTime();
        if (units < 0) throw AnirufException.invalidArgument("Negative read cost");
        var byKey = samples.computeIfAbsent(type, ignored -> new HashMap<>());
        if (!byKey.containsKey(key)) {
            if (units > 0) {
                if (units > maxRead) {
                    throw AnirufException.invalidArgument("Read requires " + units + " units, maximum is " + maxRead);
                }
                int reserve = units == 1 ? 0 : lightReserve;
                if (units > budget - used - reserve || !tryAcquire(1)) throw new QueryBudgetException();
                budget -= units - 1;
                slice = Math.min(slice, budget);
            }
            byKey.put(key, reader.get());
        }
        return type.cast(byKey.get(key));
    }

    /** A slice costs at least one unit. Reserve the size of batched reads before touching the world. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.PROGRESS})
    public int remaining() {
        checkActive();
        return slice - used;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public boolean tryAcquire(int units) {
        if (units <= 0) throw AnirufException.invalidArgument("Sample units must be positive");
        if (units > remaining()) return false;
        used += units;
        return true;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    boolean begin(@InfoParam(ParamTag.CONSTRAINT) int limit) {
        slice = Math.min(budget, limit);
        used = 0;
        active = slice > 0;
        return active;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    void end() {
        budget -= Math.max(1, used);
        active = false;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.ASSESSMENT})
    private void checkActive() {
        if (Thread.currentThread() != owner || !active) {
            throw AnirufException.invalidState("World samples are only available during a server tick slice");
        }
    }
}
