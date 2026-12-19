package mcbot.forge.aniruf;

import static org.junit.Assert.*;

import java.util.Optional;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.common.domain.VecCoords;
import mcbot.forge.world.chunk.TicketTable;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.junit.Test;

public class ForgeAnirufViewChunksTest extends TerrainFixture {
    private static final String WORLD = "minecraft:overworld";
    private final TicketTable world = new TicketTable();
    private final ChunkRef target = new ChunkRef(WORLD, 0, 5);

    @Test public void observationRequestsFullTerrainWithoutTickingAndDoesNotRemoveOtherOwners()
            throws ReflectiveOperationException {
        var access = world.access(WORLD);
        var pos = new ChunkPos(0, 5);
        assertTrue(access.request(target));
        assertEquals(0, world.lastRegionRadius);
        world.flushTicking();
        assertTrue(world.hasTickets());
        assertFalse(world.inBlockTickingRange(pos.toLong()));
        assertFalse(world.inEntityTickingRange(pos.toLong()));
        assertFalse(world.shouldForceTicks(pos.toLong()));

        var other = world.access(WORLD);
        assertTrue(other.request(target));
        access.release(target);
        access.release(target);
        assertTrue(world.hasTickets());
        world.addRegionTicket(TicketType.PLAYER, pos, 12, pos);
        other.release(target);
        assertTrue(world.hasTickets());
        world.removeRegionTicket(TicketType.PLAYER, pos, 12, pos);
        assertFalse(world.hasTickets());
    }

    @Test public void respectsSharedTerrainLevelAndBorderEvenWhenBorderShrinks() {
        var access = world.access(WORLD);
        world.loaded.add(target);
        assertTrue(access.isLoaded(target));
        assertFalse(access.request(target));
        assertFalse(access.request(new ChunkRef("minecraft:the_end", 0, 5)));
        assertFalse(access.request(new ChunkRef(WORLD, Integer.MIN_VALUE, 0)));
        assertFalse(world.hasTickets());
        world.loaded.clear();
        assertTrue(access.request(target));
        world.border.setSize(32);
        access.release(target);
        assertFalse(access.request(target));
        assertFalse(world.hasTickets());
    }

    @Test public void sparseDemandReleasesOnRespawnAndDimensionChangeAndCannotRestartAfterClosing() {
        var controller = new ForgeAnirufViewChunks(ray -> {
            boolean ahead = ray.getDirection().z() > 0.999;
            return new RaycastResult(ahead ? RaycastHitKind.UNLOADED : RaycastHitKind.BLOCK,
                    new VecCoords(8, 64, ahead ? 80 : 9), ahead ? 72 : 1, Optional.empty(), Optional.empty());
        });
        var initial = view(WORLD);
        controller.tick(0, initial, () -> world.access(WORLD));
        controller.tick(5, initial, () -> { throw new AssertionError("recreated owner"); });
        assertTrue(world.hasTickets());
        var replacement = view(WORLD);
        controller.tick(6, replacement, () -> world.access(WORLD));
        assertFalse(world.hasTickets());
        controller.tick(11, replacement, () -> world.access(WORLD));
        assertTrue(world.hasTickets());
        var end = new TicketTable();
        var arrival = view("minecraft:the_end");
        controller.tick(12, arrival, () -> end.access("minecraft:the_end"));
        assertFalse(world.hasTickets());
        controller.tick(17, arrival, () -> end.access("minecraft:the_end"));
        assertTrue(end.hasTickets());
        controller.close();
        controller.close();
        controller.tick(18, initial, () -> { throw new AssertionError("reopened"); });
        assertFalse(end.hasTickets());
    }

    private static ChunkView view(String dimension) {
        var body = new EntityRef(AnirufEmbodimentIdentity.EMBODIMENT_UUID, dimension);
        return new ChunkView(new AnirufRef(body), new VecCoords(8, 64, 8), 0f, 0f, 12);
    }
}
