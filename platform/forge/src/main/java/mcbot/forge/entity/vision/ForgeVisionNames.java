package mcbot.forge.entity.vision;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;

/** Resolve only vanilla entity registry keys on the encoder worker. Never read display names,
 * the active language, or server / player resource pack translations. */
final class ForgeVisionNames {
    private static final String PREFIX = "entity.minecraft.";
    private static Map<String, String> names;

    private ForgeVisionNames() {}

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static synchronized Map<String, String> chinese(VanillaPackResources resources) {
        if (names == null) names = load(resources);
        return names;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Map<String, String> load(VanillaPackResources resources) {
        try {
            var source = resources.getResource(PackType.CLIENT_RESOURCES, new ResourceLocation("minecraft", "lang/zh_cn.json"));
            if (source == null) return Map.of();
            var entries = new HashMap<String, String>();
            try (var input = source.get()) {
                Language.loadFromJson(input, (key, value) -> {
                    if (key.startsWith(PREFIX) && value.matches("\\p{IsHan}{1,16}")) {
                        entries.put("minecraft:" + key.substring(PREFIX.length()), value);
                    }
                });
            }
            return Map.copyOf(entries);
        } catch (IOException | RuntimeException unavailable) {
            // Missing local language files must never turn unknown identities into labels.
            return Map.of();
        }
    }
}
