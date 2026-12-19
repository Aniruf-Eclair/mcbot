package mcbot.forge.aniruf;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentListener;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ForgeAnirufSession implements AnirufSession {
    private final Supplier<MinecraftServer> server;
    private final ForgeAnirufTickScheduler tickScheduler;
    private final AtomicLong lastDispatchWorldTime;
    private ForgeAnirufSessionTickCommit tickCommit;
    private AnirufEmbodimentListener embodimentListener;
    private ServerPlayer companion;
    private volatile AnirufRef bound;
    private volatile AnirufTickDriver tickDriver = AnirufTickDrivers.noOp();

    public ForgeAnirufSession(
            Supplier<MinecraftServer> server,
            ForgeAnirufTickScheduler tickScheduler,
            AtomicLong lastDispatchWorldTime) {
        this.server = server;
        this.tickScheduler = tickScheduler;
        this.lastDispatchWorldTime = lastDispatchWorldTime;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void wire(ForgeAnirufSessionTickCommit commit, AnirufEmbodimentListener embodimentListener) {
        this.tickCommit = commit;
        this.embodimentListener = embodimentListener;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public Optional<AnirufRef> bound() {
        return Optional.ofNullable(bound);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void bind(@InfoParam(ParamTag.REFERENCE) EntityRef controlledBody) {
        ServerPlayer player = ForgeEntityRefs.resolvePlayer(server.get(), controlledBody)
                .orElseThrow(() -> new IllegalArgumentException("Not a live player entity: " + controlledBody.uuid()));
        if (bound != null && tickCommit != null) tickCommit.clearIdleBinding();
        companion = ForgeAnirufEmbodiment.isCompanion(player) ? player : null;
        bound = new AnirufRef(controlledBody);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void clear() {
        AnirufRef ref = bound;
        if (ref != null && tickCommit != null) {
            tickCommit.movementBridge().clear(ref.uuid());
            tickCommit.activityEngine().clear(ref);
            tickCommit.clearPulseEnrichment();
        }
        bound = null;
        companion = null;
        tickScheduler.cancelAll();
        tickDriver = AnirufTickDrivers.noOp();
        lastDispatchWorldTime.set(0L);
    }

    @Override
    public AnirufActivityReader activities() {
        return tickCommit != null ? tickCommit.activityEngine() : mcbot.platform.api.aniruf.activity.AnirufActivityReaders.none();
    }

    @Override
    public void setTickDriver(AnirufTickDriver driver) {
        this.tickDriver = driver != null ? driver : AnirufTickDrivers.noOp();
    }

    @Override
    public AnirufTickDriver tickDriver() {
        return tickDriver;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void tick() {
        AnirufRef ref = bound;
        if (ref == null) return;
        MinecraftServer current = server.get();
        ServerPlayer player = companion == null
                ? ForgeEntityRefs.resolvePlayer(current, ref.entity()).orElse(null)
                : current.getPlayerList().getPlayer(ref.uuid());
        if (companion != null && (player != companion || player.isRemoved()
                || !ref.dimensionKey().equals(ForgeEntityRefs.dimensionKey(player.level())))) {
            // Respawn can replace the player without changing the UUID. A portal can change
            // the level without replacing the player. Neither may inherit old scheduled actions.
            clear();
            if (ForgeAnirufEmbodiment.isCompanion(player) && !player.isRemoved() && player.isAlive()
                    && player.serverLevel().getEntity(ref.uuid()) == player) {
                embodimentListener.onBodyReplaced(ForgeEntityRefs.entityRef(player));
            }
            return;
        }
        if (player == null || player.isRemoved()) {
            if (tickCommit != null) {
                tickCommit.activityEngine().clear(ref);
                tickCommit.clearPulseEnrichment();
            }
            bound = null;
            return;
        }
        long worldTime = player.serverLevel().getGameTime();
        lastDispatchWorldTime.set(worldTime);
        tickScheduler.dispatchDue(ref, worldTime);
        AnirufTickSinkCollector collector = AnirufTickSinkCollector.create();
        AnirufTickDriver driver = tickDriver;
        boolean idle = driverAllowsIdle(driver);
        driver.tick(ref, worldTime, collector);
        if (tickCommit != null) {
            tickCommit.commit(ref, worldTime, current.getTickCount(), collector,
                    idle && driver == tickDriver && ref == bound && player == companion ? player : null);
        }
    }

    // A planning driver can be silent for many ticks. A completed slice can stay installed.
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    static boolean driverAllowsIdle(AnirufTickDriver driver) {
        return driver == AnirufTickDrivers.noOp() || driver.isFinished();
    }
}
