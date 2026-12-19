package mcbot.aniruf.behavior.move.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.world.collision.WorldCollisionRead;

/** Server-thread observations required for executing action routes. */
@Data
public final class MoveAccess {
    @NonNull private final EntityDetailRead details;
    @NonNull private final BlockRead blocks;
    @NonNull private final WorldCollisionRead collisions;
    @NonNull private final AnirufBackpackAccess backpack;
    @NonNull private final PlayerRead players;
}
