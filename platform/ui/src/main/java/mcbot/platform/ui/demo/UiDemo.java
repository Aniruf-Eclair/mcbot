package mcbot.platform.ui.demo;

import mcbot.platform.ui.UiPlatforms;

public final class UiDemo {
    private UiDemo() {}

    public static void registerComponents() {
        final var port = UiPlatforms.require();
        port.registerComponent(DevGreetingScreen.class);
        port.registerComponent(AgentShellScreen.class);
        port.registerComponent(DemoStatsChip.class);
        port.registerComponent(DemoHintPanel.class);
    }
}