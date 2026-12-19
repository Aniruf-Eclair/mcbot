package mcbot.forge.entity.vision;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Detached 16×16 item pixels for vision HUD; produced on the render thread, consumed by the encoder worker. */
@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeVisionItemIcons {
    private static final int SIZE = 16;
    private static final ConcurrentHashMap<String, int[]> CACHE = new ConcurrentHashMap<>();

    private ForgeVisionItemIcons() {}

    @SubscribeEvent
    static void onReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new SimplePreparableReloadListener<Object>() {
            @Override
            protected Object prepare(ResourceManager manager, ProfilerFiller profiler) {
                CACHE.clear();
                return this;
            }

            @Override
            protected void apply(Object prepared, ResourceManager manager, ProfilerFiller profiler) {}
        });
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INVENTORY})
    static void attach(@InfoParam(ParamTag.EVIDENCE) VisionInventoryOverlay overlay) {
        if (overlay == null || !overlay.paintsHud()) return;
        Set<String> ids = new HashSet<>();
        collect(ids, overlay.getHotbar());
        collect(ids, overlay.getMainOccupied());
        collect(ids, overlay.getSideLeft());
        collect(ids, overlay.getSideRight());
        for (String id : ids) {
            int[] pixels = CACHE.computeIfAbsent(id, ForgeVisionItemIcons::renderIcon);
            if (pixels != null) stamp(overlay, id, pixels);
        }
    }

    private static void collect(Set<String> ids, java.util.List<VisionInventoryOverlay.Entry> entries) {
        if (entries == null) return;
        for (var entry : entries) {
            if (entry != null && entry.getItemId() != null && !entry.getItemId().isBlank()) ids.add(entry.getItemId());
        }
    }

    private static void stamp(VisionInventoryOverlay overlay, String itemId, int[] pixels) {
        stampList(overlay.getHotbar(), itemId, pixels);
        stampList(overlay.getMainOccupied(), itemId, pixels);
        stampList(overlay.getSideLeft(), itemId, pixels);
        stampList(overlay.getSideRight(), itemId, pixels);
    }

    private static void stampList(java.util.List<VisionInventoryOverlay.Entry> entries, String itemId, int[] pixels) {
        if (entries == null) return;
        for (var entry : entries) {
            if (entry != null && itemId.equals(entry.getItemId())) entry.setIconArgb(pixels);
        }
    }

    private static int[] renderIcon(String itemId) {
        int hash = Math.abs(itemId.hashCode());
        int accent = 0xFF000000 | (hash & 0x00FFFFFF);
        int[] rgb = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                boolean edge = x == 0 || y == 0 || x == SIZE - 1 || y == SIZE - 1;
                rgb[y * SIZE + x] = edge ? 0xFF1A2428 : accent;
            }
        }
        return rgb;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    static void clearCache() { CACHE.clear(); }

    static int cacheSize() { return CACHE.size(); }
}