package mcbot.forge.aniruf.inventory.menu;

import java.util.List;
import mcbot.aniruf.interact.AnirufMenuInteraction;
import mcbot.aniruf.ui.AnirufBackpackPanel;
import mcbot.aniruf.ui.AnirufMenuPanel;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.RegisterEvent;

import static mcbot.aniruf.ui.AnirufBackpackPanel.EQUIPMENT_LEFT;
import static mcbot.aniruf.ui.AnirufBackpackPanel.EQUIPMENT_TOP;
import static mcbot.aniruf.ui.AnirufBackpackPanel.OFFHAND_LEFT;
import static mcbot.aniruf.ui.AnirufBackpackPanel.OFFHAND_TOP;
import static mcbot.aniruf.ui.AnirufBackpackPanel.PITCH;

/** Both inventories stay registered for native sync. The server opens transfers per viewer. */
@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeAnirufMenu extends AbstractContainerMenu {
    static final int EXPAND_INVENTORY = 9;
    static final int COLLAPSE_INVENTORY = 10;
    static final MenuType<ForgeAnirufMenu> TYPE = IForgeMenuType.create((id, inventory, buf) ->
            new ForgeAnirufMenu(id, inventory, buf.readVarInt(), null));
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mcbot", "aniruf_inventory");
    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final ResourceLocation[] ARMOR_ICONS = {
            InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
    };

    private final Inventory viewerInventory;
    private final int viewerStart;
    @InfoParam(ParamTag.QUANTITY)
    private final DataSlot expanded = DataSlot.standalone();
    @InfoParam(ParamTag.IDENTITY)
    private final int companionId;
    private final ForgeAnirufMenuAccess view;
    @InfoParam(ParamTag.STATUS)
    private final ContainerData status;
    private ForgeAnirufEffects effects;
    private Slot carriedFrom;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.MENU, ID, () -> TYPE);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static boolean open(@InfoParam(ParamTag.SUBJECT) ServerPlayer viewer,
            @InfoParam(ParamTag.SUBJECT) ServerPlayer body) {
        return open(new ForgeAnirufMenuAccess(viewer, body));
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private static boolean open(ForgeAnirufMenuAccess view) {
        if (view.viewer.containerMenu != view.viewer.inventoryMenu || !view.valid()) return false;
        int companionId = view.body.getId();
        NetworkHooks.openScreen(view.viewer, new SimpleMenuProvider(
                (id, inventory, player) -> new ForgeAnirufMenu(id, inventory, companionId, view),
                view.body.getDisplayName()), buf -> buf.writeVarInt(companionId));
        return true;
    }

    private ForgeAnirufMenu(
            @InfoParam(ParamTag.IDENTITY) int id,
            @InfoParam(ParamTag.SUBJECT) Inventory inventory,
            @InfoParam(ParamTag.IDENTITY) int companionId, ForgeAnirufMenuAccess view) {
        super(TYPE, id);
        this.viewerInventory = inventory;
        this.companionId = companionId;
        this.view = view;
        status = view == null ? new SimpleContainerData(ForgeAnirufMenuAccess.SIZE) : view;
        addDataSlots(status);
        addDataSlot(expanded);
        addInventory(view == null ? new SimpleContainer(Inventory.SLOT_OFFHAND + 1) : view.body.getInventory(), 0);
        viewerStart = slots.size();
        addInventory(inventory, AnirufMenuPanel.PLAYER_PANEL_X);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private void addInventory(@InfoParam(ParamTag.SUBJECT) Container items, int left) {
        for (var cell : AnirufBackpackPanel.BACKPACK) {
            addSlot(new InventorySlot(items, cell.getInventoryIndex(), left + cell.getX(), cell.getY(), null));
        }
        for (int i = 0; i < ARMOR.length; i++) {
            int index = Inventory.INVENTORY_SIZE + ARMOR[i].getIndex();
            addSlot(new InventorySlot(items, index, left + EQUIPMENT_LEFT, EQUIPMENT_TOP + i * PITCH, ARMOR[i])
                    .setBackground(InventoryMenu.BLOCK_ATLAS, ARMOR_ICONS[i]));
        }
        addSlot(new InventorySlot(items, Inventory.SLOT_OFFHAND, left + OFFHAND_LEFT, OFFHAND_TOP, EquipmentSlot.OFFHAND)
                .setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD));
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean expanded() {
        return expanded.get() == 1;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public int companionId() {
        return companionId;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    int status(int index) {
        return status.get(index);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    int food(@InfoParam(ParamTag.SUBJECT) boolean viewer) {
        return status(viewer ? ForgeAnirufMenuAccess.VIEWER_FOOD : ForgeAnirufMenuAccess.FOOD);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    int saturationTenths(@InfoParam(ParamTag.SUBJECT) boolean viewer) {
        return status(viewer ? ForgeAnirufMenuAccess.VIEWER_SATURATION : ForgeAnirufMenuAccess.SATURATION);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    List<MobEffectInstance> effects() {
        return effects == null ? List.of() : effects.at(viewerInventory.player.level().getGameTime());
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    void receiveEffects(ForgeAnirufEffects update) {
        if (view == null && update.matchesMenu(containerId, companionId)) effects = update;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (view == null || view.viewer.containerMenu != this) return;
        var active = view.body.getActiveEffectsMap();
        long now = view.body.level().getGameTime();
        if (effects == null ? active.isEmpty() : effects.matches(active, now)) return;
        effects = new ForgeAnirufEffects(containerId, companionId, now, active.values());
        ForgeAnirufEffectNetwork.send(view.viewer, effects);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean clickMenuButton(@InfoParam(ParamTag.PARTICIPANT) Player player, int index) {
        if (view == null || player != view.viewer || player.containerMenu != this || !acceptsButton(index)) return false;
        if (Inventory.isHotbarSlot(index)) return view.selectHotbarSlot(index);
        if (!stillValid(player)) return false;
        resetQuickCraft();
        expanded.set(index == EXPAND_INVENTORY ? 1 : 0);
        return true;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean acceptsButton(int index) {
        if (!getCarried().isEmpty()) return false;
        return switch (index) {
            case EXPAND_INVENTORY -> !expanded();
            case COLLAPSE_INVENTORY -> expanded();
            default -> Inventory.isHotbarSlot(index);
        };
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public boolean stillValid(@InfoParam(ParamTag.PARTICIPANT) Player player) {
        return player == viewerInventory.player && (view == null || view.valid());
    }

    /** Check live authority, including while the inventory is closed for the settings screen. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public boolean allowsSettings(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return view != null && getCarried().isEmpty() && stillValid(player) && view.mayConfigure();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public boolean reopen(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return view != null && player == view.viewer && open(view);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public void clicked(@InfoParam(ParamTag.TYPE) int slot, int button, ClickType click,
            @InfoParam(ParamTag.PARTICIPANT) Player player) {
        if (player == null || player.containerMenu != this || !stillValid(player) || !acceptsClick(slot, button, click)) {
            resetQuickCraft();
            return;
        }
        super.clicked(slot, button, click, player);
        if (getCarried().isEmpty()) carriedFrom = null;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public void removed(@InfoParam(ParamTag.PARTICIPANT) Player player) {
        // Vanilla gives the cursor stack to the viewer. In single-panel mode it belongs to Aniruf.
        if (view != null && !expanded() && !getCarried().isEmpty()) {
            boolean present = view.companionPresent();
            ItemStack overflow = releaseCompanionCursor(present);
            if (!overflow.isEmpty()) (present ? view.body : player).drop(overflow, false);
        }
        super.removed(player);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    ItemStack releaseCompanionCursor(@InfoParam(ParamTag.STATUS) boolean present) {
        ItemStack stack = getCarried();
        Slot source = carriedFrom;
        setCarried(ItemStack.EMPTY);
        carriedFrom = null;
        if (!present || stack.isEmpty()) return stack;
        if (source != null) source.safeInsert(stack);
        if (!stack.isEmpty()) moveItemStackTo(stack, 0, Inventory.INVENTORY_SIZE, false);
        return stack;
    }

    /** Never delegate dropping, cloning or an invalid slot/button pair to the native menu. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean acceptsClick(int index, int button, ClickType click) {
        boolean inside = index >= 0 && index < slots.size() && getSlot(index).isActive();
        if (click == ClickType.QUICK_CRAFT) {
            if (button < 0 || button > getQuickcraftMask(QUICKCRAFT_HEADER_END, QUICKCRAFT_TYPE_GREEDY)) return false;
            return switch (getQuickcraftHeader(button)) {
                case QUICKCRAFT_HEADER_START, QUICKCRAFT_HEADER_END -> index == SLOT_CLICKED_OUTSIDE;
                case QUICKCRAFT_HEADER_CONTINUE -> inside;
                default -> false;
            };
        }
        if (!inside) return false;
        return switch (click) {
            case PICKUP, PICKUP_ALL -> button == 0 || button == 1;
            // Both vanilla hotkeys (including F) and our shift-click route touch the viewer.
            case QUICK_MOVE -> expanded() && (button == 0 || button == 1);
            case SWAP -> expanded() && canSwap(getSlot(index), button);
            default -> false;
        };
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.ASSESSMENT})
    private boolean canSwap(@InfoParam(ParamTag.TARGET) Slot target, int button) {
        if (!Inventory.isHotbarSlot(button) && button != Inventory.SLOT_OFFHAND) return false;
        // Vanilla can drop the displaced item if the incoming stack only partly fits the occupied slot.
        ItemStack incoming = viewerInventory.getItem(button);
        return !target.hasItem() || incoming.getCount() <= target.getMaxStackSize(incoming);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    @Override
    public ItemStack quickMoveStack(@InfoParam(ParamTag.PARTICIPANT) Player player, int index) {
        if (!acceptsClick(index, 0, ClickType.QUICK_MOVE) || !stillValid(player)) return ItemStack.EMPTY;
        if (view != null && player.containerMenu != this) return ItemStack.EMPTY;
        Slot source = getSlot(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        int start = AnirufMenuInteraction.quickMoveTarget(index, viewerStart, Inventory.INVENTORY_SIZE);
        ItemStack stack = source.getItem();
        ItemStack original = stack.copy();
        if (!moveItemStackTo(stack, start, start + Inventory.INVENTORY_SIZE, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
        else source.setChanged();
        source.onTake(player, stack);
        return original;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.ASSESSMENT})
    @Override
    public boolean canDragTo(@InfoParam(ParamTag.TYPE) Slot slot) {
        return slot.isActive();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.ASSESSMENT})
    @Override
    public boolean canTakeItemForPickAll(@InfoParam(ParamTag.SUBJECT) ItemStack stack,
            @InfoParam(ParamTag.TYPE) Slot slot) {
        return slot.isActive();
    }

    private final class InventorySlot extends Slot {
        @InfoParam(ParamTag.SUBJECT)
        private final EquipmentSlot equipment;

        InventorySlot(@InfoParam(ParamTag.SUBJECT) Container items, int index,
                @InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int y,
                @InfoParam(ParamTag.SUBJECT) EquipmentSlot equipment) {
            super(items, index, x, y);
            this.equipment = equipment;
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        private Player owner() {
            if (container instanceof Inventory inventory) return inventory.player;
            Player viewer = viewerInventory.player;
            return viewer != null && viewer.level().getEntity(companionId) instanceof Player body ? body : null;
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        @Override
        public boolean isActive() {
            return index < viewerStart || expanded();
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        @Override
        public int getMaxStackSize() {
            return isArmor() ? 1 : super.getMaxStackSize();
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        private boolean isArmor() {
            return equipment != null && equipment.getType() == EquipmentSlot.Type.ARMOR;
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        @Override
        public boolean mayPickup(@InfoParam(ParamTag.PARTICIPANT) Player player) {
            return isActive() && player == viewerInventory.player && (!isArmor()
                    || !EnchantmentHelper.hasBindingCurse(getItem()) || (player != null && player.isCreative()));
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        @Override
        public boolean mayPlace(@InfoParam(ParamTag.SUBJECT) ItemStack stack) {
            if (!isActive()) return false;
            if (!isArmor()) return true;
            Player owner = owner();
            return owner != null && stack.canEquip(equipment, owner);
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.INTENTION})
        @Override
        public void setByPlayer(@InfoParam(ParamTag.SUBJECT) ItemStack stack) {
            if (!isActive()) return;
            if (equipment != null && Equipable.get(stack) != null) {
                Player owner = owner();
                if (owner != null) owner.onEquipItem(equipment, getItem(), stack);
            }
            super.setByPlayer(stack);
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.INTENTION})
        @Override
        public void set(@InfoParam(ParamTag.SUBJECT) ItemStack stack) {
            // Clientbound sync writes both inventories even while the player's slots are hidden.
            if (view == null || isActive()) super.set(stack);
        }

        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        @Override
        public ItemStack remove(@InfoParam(ParamTag.QUANTITY) int amount) {
            if (!isActive()) return ItemStack.EMPTY;
            ItemStack taken = super.remove(amount);
            // Preserve the first vacancy across exchanges, drag splitting and double-click collection.
            if (!expanded() && getCarried().isEmpty() && !taken.isEmpty()) carriedFrom = this;
            return taken;
        }
    }
}
