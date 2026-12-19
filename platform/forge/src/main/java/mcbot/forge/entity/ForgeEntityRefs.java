package mcbot.forge.entity;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.player.PlayerRef;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Maps {@link EntityRef} ↔ native entities on the server thread. */
public final class ForgeEntityRefs {
    private ForgeEntityRefs() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static String dimensionKey(Level level) {
        return level.dimension().location().toString();
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static EntityRef entityRef(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        return new EntityRef(entity.getUUID(), dimensionKey(entity.level()));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static AnirufRef anirufRef(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return new AnirufRef(entityRef(player));
    }

    /** @param excludedControlledBody bound {@link AnirufRef#uuid()}; must not equal {@code player}'s UUID */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static PlayerRef playerRef(
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.IDENTITY) UUID excludedControlledBody) {
        Objects.requireNonNull(excludedControlledBody, "excludedControlledBody");
        UUID id = player.getUUID();
        if (id.equals(excludedControlledBody)) {
            throw new IllegalArgumentException("Controlled body is aniruf; use AnirufRef, not PlayerRef");
        }
        return new PlayerRef(entityRef(player));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static PlayerRef playerRef(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return new PlayerRef(entityRef(player));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static Optional<Entity> resolve(MinecraftServer server, @InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        ServerLevel level = level(server, ref.dimensionKey());
        if (level == null) return Optional.empty();
        Entity entity = level.getEntity(ref.uuid());
        return Optional.ofNullable(entity);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static Optional<ServerPlayer> resolvePlayer(MinecraftServer server,
            @InfoParam(ParamTag.REFERENCE) PlayerRef ref) {
        return resolvePlayer(server, ref.entity());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static Optional<ServerPlayer> resolvePlayer(MinecraftServer server,
            @InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        return resolve(server, ref).filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static ServerLevel level(MinecraftServer server, @InfoParam(ParamTag.DIMENSION) String dimensionKey) {
        ResourceLocation id = ResourceLocation.tryParse(dimensionKey);
        if (id == null) return null;
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, id);
        return server.getLevel(key);
    }
}