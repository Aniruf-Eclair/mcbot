package mcbot.forge.entity.simulate;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRead;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.simulate.EntitySimulation;
import mcbot.platform.api.entity.simulate.constant.EntitySimulationLimits;
import mcbot.platform.api.entity.simulate.domain.EntitySimulationParam;
import mcbot.platform.api.entity.simulate.domain.EntitySimulationResult;
import mcbot.platform.api.entity.simulate.exception.EntitySimulationDisabledException;
import mcbot.platform.api.entity.simulate.exception.EntitySimulationException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;

/**
 * In-place forward ticks for one {@link LivingEntity} mob on the server thread, then rolls entity NBT/RNG back.
 *
 * <p>Does not rewind side effects on the level, other entities, or clients. See {@link EntitySimulation} for limits.
 */
public final class ForgeEntitySimulation implements EntitySimulation {
    private final Supplier<MinecraftServer> server;
    private final ForgeEntityRead entityRead;
    private volatile boolean enabled;

    public ForgeEntitySimulation(Supplier<MinecraftServer> server, ForgeEntityRead entityRead) {
        this.server = server;
        this.entityRead = entityRead;
    }

    /** Applies {@code entitySimulationEnabled} from {@code serverconfig/mcbot-server.toml} when present. */
    @InfoMethod({MethodTag.CAPABILITY, MethodTag.STATE})
    public void applyServerConfig(MinecraftServer server) {
        setEnabled(ForgeEntitySimulationConfig.readEnabledFromServerConfig(server));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    @Override
    public boolean enabled() {
        return enabled;
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.STATE})
    @Override
    public void setEnabled(@InfoParam(ParamTag.CONSTRAINT) boolean enabled) {
        assertServerThread();
        this.enabled = enabled;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.MOVEMENT, MethodTag.PREDICTION})
    @Override
    public EntitySimulationResult forward(@InfoParam(ParamTag.GOAL) EntitySimulationParam param) {
        if (!enabled) {
            throw new EntitySimulationDisabledException();
        }
        assertServerThread();
        int tickCount = param.getTickCount();
        if (tickCount < 1 || tickCount > EntitySimulationLimits.MAX_TICKS) {
            throw new EntitySimulationException(
                    "tickCount must be between 1 and " + EntitySimulationLimits.MAX_TICKS + " inclusive");
        }
        EntityRef ref = param.getRef();
        MinecraftServer minecraftServer = server.get();
        Entity entity = ForgeEntityRefs.resolve(minecraftServer, ref)
                .orElseThrow(() -> new EntitySimulationException("Entity not found: " + ref.uuid()));
        if (entity instanceof Player) {
            throw new EntitySimulationException(
                    "Forward simulation supports living NPC mobs only, not players or aniruf bodies: " + ref.uuid());
        }
        if (!(entity instanceof LivingEntity living)) {
            throw new EntitySimulationException("Forward simulation requires a living entity: " + ref.uuid());
        }
        if (!entity.isAlive()) {
            throw new EntitySimulationException("Entity is not alive: " + ref.uuid());
        }

        CompoundTag savedState = new CompoundTag();
        entity.saveWithoutId(savedState);
        var entityRandom = ForgeEntityRandomState.entityRandom(entity);
        ForgeEntityRandomState randomState = ForgeEntityRandomState.capture(entityRandom);
        EntitySnapshot before = entityRead.read(ref);

        try {
            for (int i = 0; i < tickCount; i++) {
                living.tick();
            }
            EntitySnapshot after = entityRead.read(ref);
            return new EntitySimulationResult(before, after, tickCount);
        } finally {
            entity.load(savedState);
            randomState.restore(entityRandom);
        }
    }

    private void assertServerThread() {
        MinecraftServer minecraftServer = server.get();
        if (minecraftServer == null || !minecraftServer.isSameThread()) {
            throw new EntitySimulationException("EntitySimulation must run on the Minecraft server thread");
        }
    }
}