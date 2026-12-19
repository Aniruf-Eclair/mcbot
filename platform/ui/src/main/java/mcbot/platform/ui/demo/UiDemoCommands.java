package mcbot.platform.ui.demo;

import mcbot.platform.ui.Ui;
import mcbot.platform.ui.UiCommandRegistration;

/** Demo client commands shared by Forge and NeoForge loaders. */
public final class UiDemoCommands {
    private UiDemoCommands() {}

    public static void registerAll(UiCommandRegistration registration) {
        registration.register("mcbot_ui_demo", () -> Ui.show(DevGreetingScreen.class));
        registration.register("mcbot_ui_shell", () -> Ui.show(AgentShellScreen.class));
    }
}