package mcbot.platform.ui.demo;

import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** Demo parent screen that embeds {@link DevGreetingScreen} as an XML component. */
@Ui
public class AgentShellScreen extends UiHost {
    public String shellTitle = "Agent shell";

    @Bind
    private void closeShell() {
        close();
    }
}