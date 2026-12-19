package mcbot.forge.aniruf.inventory.menu;

import lombok.RequiredArgsConstructor;
import mcbot.aniruf.interact.AnirufMenuInteraction;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.menu.AnirufMenuAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraftforge.common.util.FakePlayer;

/** The server's live view of a single viewer and companion, including synchronized display data. */
@RequiredArgsConstructor
final class ForgeAnirufMenuAccess implements AnirufMenuAccess, ContainerData {
    static final int SELECTED = 0;
    static final int HEALTH = 1;
    static final int MAX_HEALTH = 2;
    static final int FOOD = 3;
    static final int SETTINGS = 4;
    static final int ARMOR = 5;
    static final int SATURATION = 6; // tenths of a food point
    static final int AIR = 7;
    static final int MAX_AIR = 8;
    // Vanilla health updates can skip changes between two positive saturation values.
    static final int VIEWER_FOOD = 9;
    static final int VIEWER_SATURATION = 10;
    static final int SIZE = 11;

    @InfoParam(ParamTag.SUBJECT)
    final ServerPlayer viewer;
    @InfoParam(ParamTag.SUBJECT)
    final ServerPlayer body;
    @InfoParam(ParamTag.REFERENCE)
    private final AnirufRef binding = currentBinding();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public AnirufRef currentBinding() {
        var context = ForgePlatformContext.getOrNull();
        return context == null ? null : context.anirufSession().bound().orElse(null);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean viewerPresent() {
        return viewer.server.isRunning() && viewer != body && !(viewer instanceof FakePlayer)
                && viewer.isAlive() && !viewer.isSpectator() && !viewer.hasDisconnected()
                && viewer.server.getPlayerList().getPlayer(viewer.getUUID()) == viewer;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean companionPresent() {
        return binding != null && binding.uuid().equals(body.getUUID())
                && body.server == viewer.server && body.isAlive()
                && body.server.getPlayerList().getPlayer(body.getUUID()) == body
                && binding.dimensionKey().equals(ForgeEntityRefs.dimensionKey(body.level()));
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean withinReach() {
        return viewer.level() == body.level() && viewer.canReach(body, 0);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean dedicated() {
        return viewer.server.isDedicatedServer();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean administrator() {
        return viewer.hasPermissions(4);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean localOwner() {
        return viewer.connection.connection.isMemoryConnection()
                && viewer.server.isSingleplayerOwner(viewer.getGameProfile());
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean valid() {
        return AnirufMenuInteraction.canView(binding, this);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean mayConfigure() {
        return AnirufMenuInteraction.canConfigure(this);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean selectHotbarSlot(int index) {
        if (!AnirufMenuInteraction.canSelectHotbar(binding, this, index)) return false;
        var param = new AnirufSelectHotbarParam();
        param.setHotbarIndex(index);
        return ForgePlatformContext.get().anirufBackpack().selectHotbarSlot(binding, param).isApplied();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public int get(int index) {
        return switch (index) {
            case SETTINGS -> mayConfigure() ? 1 : 0;
            case VIEWER_FOOD -> status(viewer, FOOD);
            case VIEWER_SATURATION -> status(viewer, SATURATION);
            default -> status(body, index);
        };
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    static int status(@InfoParam(ParamTag.SUBJECT) Player body, int index) {
        return switch (index) {
            case SELECTED -> body.getInventory().selected;
            case HEALTH -> (int) Math.ceil(body.getHealth());
            case MAX_HEALTH -> (int) Math.ceil(body.getMaxHealth());
            case FOOD -> body.getFoodData().getFoodLevel();
            case ARMOR -> body.getArmorValue();
            case SATURATION -> Math.round(10 * body.getFoodData().getSaturationLevel());
            case AIR -> body.getAirSupply();
            case MAX_AIR -> body.getMaxAirSupply();
            default -> 0;
        };
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public void set(int index, int value) {
        // Only the client's SimpleContainerData accepts updates.
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public int getCount() {
        return SIZE;
    }
}
