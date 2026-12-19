package mcbot.neoforge.ui;

import com.mojang.brigadier.CommandDispatcher;
import mcbot.platform.ui.demo.UiDemoCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import static net.minecraft.commands.Commands.literal;

@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class UiClientCommands {
    private UiClientCommands() {}

    @SubscribeEvent
    static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        UiDemoCommands.registerAll((name, action) -> dispatcher.register(literal(name).executes(ctx -> {
            action.run();
            return 0;
        })));
    }
}