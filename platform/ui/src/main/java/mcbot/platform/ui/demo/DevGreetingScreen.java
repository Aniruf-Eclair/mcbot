package mcbot.platform.ui.demo;

import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** Small demo screen for {@link mcbot.platform.ui.Ui#show(Class)}. */
@Ui
public class DevGreetingScreen extends UiHost {
    @Bind
    public String name = "World";

    @Bind("sayHello")
    private void onHello() {
        name = name == null || name.isBlank() ? "World" : name.trim();
        refreshTemplates();
    }

    @Bind
    private void closeScreen() {
        close();
    }
}