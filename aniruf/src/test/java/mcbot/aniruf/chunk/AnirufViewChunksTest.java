package mcbot.aniruf.chunk;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.aniruf.chunk.enums.ChunkNeed;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.chunk.WorldChunkAccess;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import org.junit.Test;

public class AnirufViewChunksTest {
    private final AnirufRef body = new AnirufRef(new EntityRef(UUID.randomUUID(), "world"));
    private final ChunkView north = view(body, 0f);
    private final ChunkRef first = ref(0, 5);
    private final Chunks access = new Chunks();
    private final List<ChunkRef> visible = new ArrayList<>();
    private final AnirufViewChunks manager = new AnirufViewChunks(access,
            (view, needed) -> visible.stream().filter(ref -> needed.apply(ref) != ChunkNeed.IGNORE).toList());

    @Test
    public void stabilizesAcrossAngleWrapAndDropsObsoleteWorkBeforeNextSample() {
        visible.addAll(List.of(first, ref(-1, 5), ref(1, 5)));
        for (int i = 0; i < 5; i++) manager.tick(i, view(body, 359.6f));
        assertTrue(access.held.isEmpty());
        manager.tick(5, north);
        manager.tick(5, north);
        assertEquals(List.of(first, ref(-1, 5)), access.requested);
        visible.clear();
        visible.add(ref(0, -5));
        for (int i = 6; i <= 10; i++) manager.tick(i, view(body, 180f));
        assertEquals(2, access.requested.size());
        manager.tick(11, view(body, 180f));
        assertEquals(ref(0, -5), access.requested.get(2));
    }

    @Test
    public void residentSharedAndOutOfBoundsChunksNeverReceiveTickets() {
        var shared = ref(5, 0);
        access.loaded.add(shared);
        visible.addAll(List.of(ref(-4, -4), shared, ref(13, 0), new ChunkRef("other", 7, 0), first));
        run(0, 10);
        assertEquals(List.of(first), access.requested);
        access.loaded.remove(shared);
        run(11, 15);
        assertEquals(List.of(first, shared), access.requested);
        manager.tick(16, new ChunkView(body, new VecCoords(0, 64, 0), 0f, 0f, 4));
        assertTrue(access.held.isEmpty());
        assertEquals(2, access.released.size());
    }

    @Test
    public void reuseDuringGraceThenReleaseAtDeadlineWithoutDroppingSharedData() {
        visible.add(first);
        run(0, 105);
        visible.clear();
        run(106, 180);
        visible.add(first);
        run(181, 215);
        assertEquals(List.of(first), access.requested);
        assertTrue(access.released.isEmpty());
        visible.clear();
        run(216, 319);
        assertTrue(access.released.isEmpty());
        manager.tick(320, north);
        assertEquals(List.of(first), access.released);
        assertTrue(access.loaded.contains(first));
    }

    @Test
    public void countsIdleRequestsAndPrefersOldestIdleLeaseOverCurrentDemand() {
        List<ChunkRef> ring = new ArrayList<>();
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) == 5) ring.add(ref(x, z));
            }
        }
        visible.addAll(ring);
        for (int tick = 0; tick <= 24; tick++) {
            int before = access.requested.size();
            manager.tick(tick, north);
            assertTrue(access.requested.size() - before <= 2);
            assertTrue(access.held.size() <= 32);
        }
        assertEquals(32, access.held.size());
        assertTrue(access.released.isEmpty());
        visible.clear();
        visible.addAll(ring.subList(0, 31));
        run(25, 29);
        visible.remove(0);
        visible.add(ring.get(32));
        manager.tick(30, north);
        assertEquals(List.of(ring.get(31)), access.released);
        assertTrue(access.held.contains(ring.get(0)));
        assertTrue(access.held.contains(ring.get(32)));
        assertEquals(32, access.held.size());
    }

    @Test
    public void loadingTimeoutBacksOffAndRejectedRequestsHaveNoLease() {
        visible.add(first);
        access.accept = false;
        run(0, 5);
        assertTrue(access.held.isEmpty());
        access.accept = true;
        access.ready = false;
        run(6, 109);
        assertTrue(access.held.contains(first));
        run(110, 209);
        assertTrue(access.held.isEmpty());
        assertEquals(List.of(first), access.released);
        manager.tick(210, north);
        assertTrue(access.held.contains(first));
    }

    @Test
    public void replacementWorldUnbindAndShutdownReleaseOnlyCurrentOwner() {
        visible.add(first);
        run(0, 5);
        var rebound = view(new AnirufRef(body.entity()), 0f);
        manager.tick(6, rebound);
        assertTrue(access.held.isEmpty());
        access.loaded.clear();
        manager.tick(11, rebound);
        manager.tick(12, view(new AnirufRef(new EntityRef(body.uuid(), "nether")), 0f));
        assertEquals(2, access.released.size());
        access.loaded.clear();
        run(13, 18);
        manager.tick(19, null);
        assertEquals(3, access.released.size());
        access.loaded.clear();
        run(20, 25);
        manager.close();
        manager.close();
        access.loaded.clear();
        run(26, 50);
        assertEquals(4, access.released.size());
        assertTrue(access.held.isEmpty());
    }

    @Test
    public void movementAcrossNegativeChunkBoundaryStopsOldRequests() {
        visible.addAll(List.of(first, ref(1, 5), ref(-1, 5)));
        run(0, 5);
        manager.tick(6, new ChunkView(body, new VecCoords(-0.1, 64, 16), 0f, 0f, 12));
        assertTrue(access.held.isEmpty());
        assertEquals(2, access.requested.size());
    }

    private void run(int from, int through) {
        for (int tick = from; tick <= through; tick++) manager.tick(tick, north);
    }

    private static ChunkView view(AnirufRef binding, float yaw) {
        return new ChunkView(binding, new VecCoords(0, 64, 0), yaw, 0f, 12);
    }

    private static ChunkRef ref(int x, int z) {
        return new ChunkRef("world", x, z);
    }

    private static final class Chunks implements WorldChunkAccess {
        final Set<ChunkRef> loaded = new HashSet<>();
        final Set<ChunkRef> held = new HashSet<>();
        final List<ChunkRef> requested = new ArrayList<>();
        final List<ChunkRef> released = new ArrayList<>();
        boolean ready = true;
        boolean accept = true;

        @Override public boolean isLoaded(ChunkRef chunk) {
            return loaded.contains(chunk);
        }

        @Override public boolean request(ChunkRef chunk) {
            if (!accept) return false;
            assertTrue(held.add(chunk));
            if (ready) loaded.add(chunk);
            requested.add(chunk);
            return true;
        }

        @Override public void release(ChunkRef chunk) {
            assertTrue(held.remove(chunk));
            released.add(chunk);
        }
    }
}
