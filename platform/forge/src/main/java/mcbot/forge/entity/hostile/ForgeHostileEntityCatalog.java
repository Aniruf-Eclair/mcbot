package mcbot.forge.entity.hostile;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.hostile.HostileEntityCatalog;
import mcbot.platform.api.entity.player.PlayerRef;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;

/**
 * Forge 1.20.1 hostile-intent catalog in the player's dimension.
 *
 * <ul>
 *   <li>{@link Mob} with {@code getTarget() == player}
 *   <li>{@link NeutralMob} with {@code isAngryAt(player)}
 * </ul>
 */
public final class ForgeHostileEntityCatalog implements HostileEntityCatalog {
    private final Supplier<MinecraftServer> server;

    public ForgeHostileEntityCatalog(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    @Override
    public List<EntityRef> hostileTo(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        ServerPlayer serverPlayer = ForgeEntityRefs.resolvePlayer(server.get(), player)
                .orElseThrow(() -> new IllegalStateException("Player not found: " + player.uuid()));
        ServerLevel level = serverPlayer.serverLevel();
        List<EntityRef> out = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (hostileToward(serverPlayer, entity)) {
                out.add(ForgeEntityRefs.entityRef(entity));
            }
        }
        return out;
    }

    /** Read the current intent of a single resolved candidate without enumerating the world. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static boolean hostileToward(@InfoParam(ParamTag.PARTICIPANT) LivingEntity observer,
            @InfoParam(ParamTag.SUBJECT) Entity candidate) {
        if (!(candidate instanceof LivingEntity living) || !living.isAlive() || living == observer) {
            return false;
        }
        if (living instanceof Mob mob && mob.getTarget() == observer) {
            return true;
        }
        return living instanceof NeutralMob neutral && neutral.isAngryAt(observer);
    }
}
