package mcbot.forge.entity.player;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRead;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import net.minecraft.server.MinecraftServer;

public final class ForgePlayerRead implements PlayerRead {
    private final ForgeEntityRead entities;
    private final Supplier<MinecraftServer> server;
    private final Supplier<Optional<UUID>> controlledBodyUuid;

    public ForgePlayerRead(
            ForgeEntityRead entities,
            Supplier<MinecraftServer> server,
            Supplier<Optional<UUID>> controlledBodyUuid) {
        this.entities = entities;
        this.server = server;
        this.controlledBodyUuid = controlledBodyUuid;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    @Override
    public EntitySnapshot read(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        requireOtherPlayer(player);
        return entities.read(player.entity());
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    @Override
    public boolean online(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        rejectIfControlledBody(player);
        return ForgeEntityRefs.resolvePlayer(server.get(), player).isPresent();
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    private void requireOtherPlayer(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        rejectIfControlledBody(player);
        ForgeEntityRefs.resolvePlayer(server.get(), player)
                .orElseThrow(() -> new IllegalStateException("Player not found: " + player.uuid()));
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    private void rejectIfControlledBody(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        controlledBodyUuid
                .get()
                .filter(uuid -> uuid.equals(player.uuid()))
                .ifPresent(uuid -> {
                    throw new IllegalArgumentException(
                            "Controlled body is aniruf; use EntityRead / aniruf ports, not PlayerRef");
                });
    }
}