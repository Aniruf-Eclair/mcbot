package mcbot.forge.aniruf;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufScheduledTick;
import mcbot.platform.api.aniruf.AnirufTickHandle;
import mcbot.platform.api.aniruf.AnirufTickScheduler;
import net.minecraft.server.MinecraftServer;

public final class ForgeAnirufTickScheduler implements AnirufTickScheduler {
    private final Supplier<MinecraftServer> server;
    private final AtomicLong lastDispatchWorldTime;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, Entry> entries = new ConcurrentHashMap<>();

    public ForgeAnirufTickScheduler(Supplier<MinecraftServer> server, AtomicLong lastDispatchWorldTime) {
        this.server = server;
        this.lastDispatchWorldTime = lastDispatchWorldTime;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTENTION})
    @Override
    public AnirufTickHandle scheduleEvery(
            @InfoParam(ParamTag.INTERVAL) int intervalTicks, AnirufScheduledTick callback) {
        if (intervalTicks < 1) {
            throw new IllegalArgumentException("intervalTicks must be >= 1: " + intervalTicks);
        }
        return register(callback, anchorWorldTime() + intervalTicks, intervalTicks);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTENTION})
    @Override
    public AnirufTickHandle scheduleOnce(@InfoParam(ParamTag.DURATION) int delayTicks, AnirufScheduledTick callback) {
        if (delayTicks < 0) {
            throw new IllegalArgumentException("delayTicks must be >= 0: " + delayTicks);
        }
        return register(callback, anchorWorldTime() + delayTicks, 0);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    @Override
    public void cancel(AnirufTickHandle handle) {
        if (handle == null) return;
        entries.remove(handle.id());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    @Override
    public void cancelAll() {
        entries.clear();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void dispatchDue(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef aniruf, long worldTimeTicks) {
        Iterator<Map.Entry<Integer, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry entry = it.next().getValue();
            if (worldTimeTicks < entry.nextFireWorldTime) continue;
            entry.callback.onTick(aniruf, worldTimeTicks);
            if (entry.intervalTicks <= 0) {
                it.remove();
            } else {
                do {
                    entry.nextFireWorldTime += entry.intervalTicks;
                } while (worldTimeTicks >= entry.nextFireWorldTime);
            }
        }
    }

    private AnirufTickHandle register(AnirufScheduledTick callback, long nextFireWorldTime, int intervalTicks) {
        int id = nextId.getAndIncrement();
        entries.put(id, new Entry(callback, nextFireWorldTime, intervalTicks));
        return new AnirufTickHandle(id);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private long anchorWorldTime() {
        long last = lastDispatchWorldTime.get();
        if (last > 0L) return last;
        MinecraftServer minecraftServer = server.get();
        if (minecraftServer == null) return 0L;
        return minecraftServer.overworld().getGameTime();
    }

    private static final class Entry {
        final AnirufScheduledTick callback;
        long nextFireWorldTime;
        final int intervalTicks;

        Entry(AnirufScheduledTick callback, long nextFireWorldTime, @InfoParam(ParamTag.INTERVAL) int intervalTicks) {
            this.callback = callback;
            this.nextFireWorldTime = nextFireWorldTime;
            this.intervalTicks = intervalTicks;
        }
    }
}