package mcbot.forge.plugin.aniruf.client;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.client.AnirufEmbodimentClientAssets;
import mcbot.platform.api.aniruf.embodiment.client.AnirufEmbodimentClientRender;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeAnirufEmbodimentClientRender implements AnirufEmbodimentClientRender {
    private static PlayerRenderer fallbackRenderer;

    private ForgeAnirufEmbodimentClientRender() {}

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    @SubscribeEvent
    public static void loadFallbackRenderer(@InfoParam(ParamTag.EVIDENCE) EntityRenderersEvent.AddLayers event) {
        fallbackRenderer = new PlayerRenderer(event.getContext(), false) {
            private final ResourceLocation skin = ResourceLocation.fromNamespaceAndPath(
                    AnirufEmbodimentClientAssets.MOD_NAMESPACE,
                    AnirufEmbodimentClientAssets.FALLBACK_ENTITY_TEXTURE_PATH);

            @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
            @Override
            public ResourceLocation getTextureLocation(@InfoParam(ParamTag.PARTICIPANT) AbstractClientPlayer player) {
                return skin;
            }
        };
    }

    @Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT)
    public static final class Draw {
        private Draw() {}

        @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
        @SubscribeEvent
        public static void draw(@InfoParam(ParamTag.EVIDENCE) RenderPlayerEvent.Pre event) {
            if (ModList.get().isLoaded(AnirufEmbodimentClientAssets.YES_STEVE_MODEL_MOD_ID)) {
                return;
            }
            AbstractClientPlayer player = (AbstractClientPlayer) event.getEntity();
            if (!AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(player.getUUID())
                    || fallbackRenderer == null
                    || event.getRenderer() == fallbackRenderer) {
                return;
            }
            event.setCanceled(true);
            fallbackRenderer.render(player, player.getYRot(), event.getPartialTick(), event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight());
        }
    }
}