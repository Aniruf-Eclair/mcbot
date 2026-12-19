package mcbot.aniruf.interact;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.aniruf.inventory.menu.AnirufMenuAccess;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.interact.PlayerEntityMenuListener;
import mcbot.platform.api.interact.domain.PlayerEntityUseParam;
import org.junit.Test;

public class AnirufMenuInteractionTest {
    private final PlayerRef viewer = new PlayerRef(new EntityRef(UUID.randomUUID(), "overworld"));
    private final EntityRef body = new EntityRef(AnirufEmbodimentIdentity.EMBODIMENT_UUID, "overworld");
    private final PlayerEntityMenuListener listener = AnirufMenuInteraction::onUse;
    private final AnirufRef opening = new AnirufRef(body);
    private final Access access = new Access();

    @Test
    public void clientConsumesWithoutServerCallsAndServerOpensOnlyOnce() {
        var opens = new AtomicInteger();
        var client = new PlayerEntityUseParam(viewer, body, true, false, true, true);
        var server = new PlayerEntityUseParam(viewer, body, true, false, true, false);
        assertTrue(listener.onUse(client, () -> opens.incrementAndGet() == 1));
        assertEquals(0, opens.get());
        assertTrue(listener.onUse(server, () -> opens.incrementAndGet() == 1));
        assertEquals(1, opens.get());
        assertFalse(listener.onUse(server, () -> false));
    }

    @Test
    public void unrelatedClicksPassThroughOnBothSides() {
        var other = new EntityRef(UUID.randomUUID(), "overworld");
        var distant = new EntityRef(body.uuid(), "nether");
        for (boolean client : new boolean[]{true, false}) {
            passes(new PlayerEntityUseParam(viewer, body, false, false, true, client));
            passes(new PlayerEntityUseParam(viewer, body, true, true, true, client));
            passes(new PlayerEntityUseParam(viewer, body, true, false, false, client));
            passes(new PlayerEntityUseParam(viewer, other, true, false, true, client));
            passes(new PlayerEntityUseParam(viewer, distant, true, false, true, client));
        }
    }

    private void passes(PlayerEntityUseParam use) {
        assertFalse(listener.onUse(use, () -> { throw new AssertionError("Unexpected menu open"); }));
    }

    @Test
    public void staleBindingsDeathUnloadingAndLossOfReachInvalidateOpenAndReturn() {
        assertTrue(AnirufMenuInteraction.canView(opening, access));
        access.current = null;
        assertFalse(AnirufMenuInteraction.canView(opening, access));
        assertFalse(AnirufMenuInteraction.canView(null, access));
        access.current = new AnirufRef(body);
        assertFalse(AnirufMenuInteraction.canView(opening, access));
        access.current = opening;
        access.viewer = false;
        assertFalse(AnirufMenuInteraction.canView(opening, access));
        access.viewer = true;
        access.companion = false;
        assertFalse(AnirufMenuInteraction.canView(opening, access));
        access.companion = true;
        access.near = false;
        assertFalse(AnirufMenuInteraction.canView(opening, access));
    }

    @Test
    public void hotbarSelectionRequiresALiveViewerButNoSettingsPermissionOrItem() {
        assertFalse(AnirufMenuInteraction.canConfigure(access));
        for (int index = 0; index < 9; index++) {
            assertTrue(AnirufMenuInteraction.canSelectHotbar(opening, access, index));
        }
        assertFalse(AnirufMenuInteraction.canSelectHotbar(opening, access, -1));
        assertFalse(AnirufMenuInteraction.canSelectHotbar(opening, access, 9));
        access.near = false;
        assertFalse(AnirufMenuInteraction.canSelectHotbar(opening, access, 0));
        access.near = true;
        access.current = new AnirufRef(body);
        assertFalse(AnirufMenuInteraction.canSelectHotbar(opening, access, 0));
    }

    @Test
    public void onlyViewerStorageQuickMovesIntoCompanionStorage() {
        for (int index = 0; index < 82; index++) {
            int destination = index >= 41 && index <= 76 ? 0 : 41;
            assertEquals(destination, AnirufMenuInteraction.quickMoveTarget(index, 41, 36));
        }
    }

    @Test
    public void lanGuestsCannotUseHostAuthorityEvenIfOperators() {
        assertFalse(AnirufMenuInteraction.canConfigure(access));
        access.op = true;
        assertFalse(AnirufMenuInteraction.canConfigure(access));
        access.owner = true;
        assertTrue(AnirufMenuInteraction.canConfigure(access));
        access.dedicated = true;
        assertTrue(AnirufMenuInteraction.canConfigure(access));
        access.op = false;
        assertFalse(AnirufMenuInteraction.canConfigure(access));
    }

    private final class Access implements AnirufMenuAccess {
        AnirufRef current = opening;
        boolean viewer = true;
        boolean companion = true;
        boolean near = true;
        boolean owner;
        boolean op;
        boolean dedicated;

        @Override public AnirufRef currentBinding() { return current; }
        @Override public boolean viewerPresent() { return viewer; }
        @Override public boolean companionPresent() { return companion; }
        @Override public boolean withinReach() { return near; }
        @Override public boolean dedicated() { return dedicated; }
        @Override public boolean localOwner() { return owner; }
        @Override public boolean administrator() { return op; }
    }
}
