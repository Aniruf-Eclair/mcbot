package mcbot.agent.integration.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import org.junit.Test;

public class AgentPublicChatPlayerReaderTest {
    private final PlayerRef player = new PlayerRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test
    public void offlinePlayerDoesNotReadSnapshot() {
        var readAttempted = new AtomicBoolean();
        var reader = new AgentPublicChatPlayerReader(new PlayerRead() {
            @Override public EntitySnapshot read(PlayerRef ignored) {
                readAttempted.set(true);
                throw new AssertionError();
            }

            @Override public boolean online(PlayerRef ignored) {
                return false;
            }
        });
        assertNull(reader.snapshot(player));
        assertEquals(false, readAttempted.get());
    }

    @Test
    public void onlineSnapshotMapsToPlacementAndOptionalLook() {
        var eyes = VecCoords.of(19.4, 110.6, -1.5);
        var view = new EntityView(-90, 0, eyes, Optional.of(10f), Optional.of(30f));
        var withView = reader(Optional.of(view)).snapshot(player);
        assertEquals(-90, withView.getLook().getYaw(), 0);
        assertEquals(1, withView.getLook().getVector().x(), 0);
        var placement = reader(Optional.empty()).snapshot(player);
        assertEquals("minecraft:overworld", placement.getDimension());
        assertEquals(19.4, placement.getX(), 0);
        assertEquals(109.0, placement.getY(), 0);
        assertEquals(-1.5, placement.getZ(), 0);
        assertNull(placement.getLook());
    }

    private static AgentPublicChatPlayerReader reader(Optional<EntityView> view) {
        return new AgentPublicChatPlayerReader(new PlayerRead() {
            @Override public EntitySnapshot read(PlayerRef ignored) {
                return snapshot("minecraft:overworld", 19.4, 109.0, -1.5, view);
            }

            @Override public boolean online(PlayerRef ignored) {
                return true;
            }
        });
    }

    private static EntitySnapshot snapshot(String dimension, double x, double y, double z, Optional<EntityView> view) {
        var ref = new EntityRef(UUID.randomUUID(), dimension);
        var placement = new EntityPlacement(VecCoords.of(x, y, z), new Coords(0, 0, 0), 0L, 0);
        return new EntitySnapshot(ref, true, placement,
                new EntityIdentity(ref.uuid(), "Dev", "minecraft:player"),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false),
                view, Optional.empty());
    }
}