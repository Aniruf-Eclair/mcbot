package mcbot.platform.ui.demo;

import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** Small embeddable stats chip for UI demos. */
@Ui
public class DemoStatsChip extends UiHost {
    public String chipLabel = "Stat";
    public String chipValue = "—";
}