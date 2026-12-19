package mcbot.aniruf.embodiment;

import static mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity.EMBODIMENT_UUID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentListener;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentOutput;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentParam;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import org.junit.Test;

public class AnirufEmbodimentLifecycleTest {
    private static final EntityRef BODY = new EntityRef(EMBODIMENT_UUID, "minecraft:overworld");
    private static final EntityRef REPLACEMENT = new EntityRef(EMBODIMENT_UUID, "minecraft:the_nether");
    private static final PlayerRef VIEWER = new PlayerRef(new EntityRef(UUID.randomUUID(), BODY.dimensionKey()));
    private final Server server = new Server();

    @Test
    public void existingViewerAllowsImmediateBindingAndDeathRebindsTheRespawnedBody() {
        server.listener.onStartupReady(true);
        assertEquals(List.of("ensure", "bind", "notify"), server.calls);
        assertSame(BODY, server.boundBody);

        server.listener.onCompanionDeath();
        assertEquals(List.of("ensure", "bind", "notify", "respawn", "bind", "notify"), server.calls);
        assertSame(REPLACEMENT, server.boundBody);
    }

    @Test
    public void firstViewerConsumesDeferredBindingAndLaterViewersOnlyReceiveTheLiveBody() {
        server.listener.onStartupReady(false);
        assertTrue(server.calls.isEmpty());
        server.listener.onViewerReady(VIEWER);
        assertEquals(List.of("ensure", "bind", "notify"), server.calls);

        PlayerRef lateViewer = new PlayerRef(new EntityRef(UUID.randomUUID(), BODY.dimensionKey()));
        server.online = REPLACEMENT;
        server.listener.onViewerReady(lateViewer);
        assertEquals(List.of("ensure", "bind", "notify", "sync"), server.calls);
        assertSame(REPLACEMENT, server.syncedBody);
        assertSame(lateViewer, server.syncedViewer);
    }

    @Test
    public void failedDeferredBindingReportsTheFailureOnceWithoutRetryingOnLogin() {
        server.creation = AnirufEmbodimentResult.fail("spawn_failed", "no level");
        server.listener.onStartupReady(false);
        server.listener.onViewerReady(VIEWER);
        server.listener.onViewerReady(VIEWER);
        assertEquals(List.of("ensure", "failure"), server.calls);
        assertSame(server.creation, server.failure);
        assertNull(server.boundBody);
    }

    @Test
    public void missingRespawnBodyDoesNotReplaceBindingOrNotifySuccess() {
        server.listener.onStartupReady(true);
        server.respawn = AnirufEmbodimentResult.ok(null);
        server.listener.onCompanionDeath();
        assertEquals(List.of("ensure", "bind", "notify", "respawn", "failure"), server.calls);
        assertSame(server.respawn, server.failure);
        assertSame(BODY, server.boundBody);
    }

    @Test
    public void pendingStartupIsLocalToItsServerAndManualBodiesStillSyncAndRespawn() {
        server.listener.onStartupReady(false);
        Server another = new Server();
        another.listener.onViewerReady(VIEWER);
        assertTrue(another.calls.isEmpty());
        another.online = BODY;
        another.listener.onViewerReady(VIEWER);
        another.listener.onCompanionDeath();
        assertEquals(List.of("sync", "respawn", "bind", "notify"), another.calls);
        server.listener.onViewerReady(VIEWER);
        assertEquals(List.of("ensure", "bind", "notify"), server.calls);
    }

    @Test
    public void liveReplacementOnlyRebindsAfterTheOldSessionWasCleared() {
        server.listener.onBodyReplaced(REPLACEMENT);
        assertEquals(List.of("bind"), server.calls);
        assertSame(REPLACEMENT, server.boundBody);
    }

    private static final class Server implements AnirufEmbodiment, AnirufSession, AnirufEmbodimentOutput {
        final AnirufEmbodimentListener listener = new AnirufEmbodimentLifecycle(this, this, this);
        final List<String> calls = new ArrayList<>();
        AnirufEmbodimentResult creation = AnirufEmbodimentResult.ok(BODY);
        AnirufEmbodimentResult respawn = AnirufEmbodimentResult.ok(REPLACEMENT);
        AnirufEmbodimentResult failure;
        EntityRef online;
        EntityRef boundBody;
        EntityRef syncedBody;
        PlayerRef syncedViewer;

        @Override
        public AnirufEmbodimentResult ensurePresent(AnirufEmbodimentParam param) {
            assertEquals(AnirufEmbodimentParam.defaults(), param);
            calls.add("ensure");
            return creation;
        }

        @Override
        public AnirufEmbodimentResult respawn() {
            calls.add("respawn");
            return respawn;
        }

        @Override
        public void bind(EntityRef body) {
            calls.add("bind");
            boundBody = body;
        }

        @Override
        public void onBound(EntityRef body) {
            assertSame(boundBody, body);
            calls.add("notify");
        }

        @Override
        public void onBindFailed(AnirufEmbodimentResult result) {
            calls.add("failure");
            failure = result;
        }

        @Override
        public void syncToViewer(EntityRef body, PlayerRef viewer) {
            calls.add("sync");
            syncedBody = body;
            syncedViewer = viewer;
        }

        @Override public Optional<EntityRef> resolvedBody() { return Optional.ofNullable(online); }
        @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(boundBody).map(AnirufRef::new); }
        @Override public void clear() { throw new AssertionError(); }
        @Override public void release() { throw new AssertionError(); }
        @Override public void tick() { throw new AssertionError(); }
        @Override public AnirufTickDriver tickDriver() { throw new AssertionError(); }
        @Override public void setTickDriver(AnirufTickDriver driver) { throw new AssertionError(); }
    }
}
