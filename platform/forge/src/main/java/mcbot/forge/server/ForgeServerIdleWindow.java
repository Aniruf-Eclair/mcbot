package mcbot.forge.server;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.server.ServerIdleListener;
import mcbot.platform.api.server.ServerIdleWindow;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;

/** Use the scheduled tick deadline, never the extended deadline for delayed vanilla tasks. */
public final class ForgeServerIdleWindow implements ServerIdleWindow {
    private static final long RESERVE_MILLIS = 3;
    private static final long MAX_NANOS = 1_500_000L;
    private final LongSupplier clock;
    private final BooleanSupplier available;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final long tick;
    @InfoParam(ParamTag.DEADLINE)
    private final long deadline;

    ForgeServerIdleWindow(@InfoParam(ParamTag.SAMPLE_TICK) long tick,
            @InfoParam(ParamTag.DURATION) long remainingMillis, LongSupplier clock, BooleanSupplier available) {
        this.tick = tick;
        this.clock = clock;
        this.available = available;
        deadline = clock.getAsLong() + Math.min(MAX_NANOS, (remainingMillis - RESERVE_MILLIS) * 1_000_000L);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    public static void dispatch(@InfoParam(ParamTag.SOURCE) MinecraftServer server, ServerIdleListener listener) {
        if (!server.isSameThread() || !server.isRunning()) return;
        long remaining = server.getNextTickTime() - Util.getMillis();
        if (remaining <= RESERVE_MILLIS) return;
        var window = new ForgeServerIdleWindow(server.getTickCount(), remaining, Util::getNanos,
                () -> server.isRunning() && server.getPendingTasksCount() == 0);
        if (window.hasTime()) listener.onIdle(window);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    @Override public long tick() { return tick; }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    @Override public boolean hasTime() {
        return clock.getAsLong() - deadline < 0 && available.getAsBoolean();
    }
}
