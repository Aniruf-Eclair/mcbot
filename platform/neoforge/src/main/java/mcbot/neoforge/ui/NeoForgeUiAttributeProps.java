package mcbot.neoforge.ui;

import com.ldtteam.blockui.PaneParams;
import java.lang.reflect.Field;
import mcbot.platform.ui.UiAttributeProps;
import mcbot.platform.ui.UiHost;

final class NeoForgeUiAttributeProps {
    private NeoForgeUiAttributeProps() {}

    static void apply(final PaneParams params, final UiHost child, final UiHost parent) {
        params.forEachAttribute((name, rawValue) -> {
            if (UiAttributeProps.isReserved(name)) {
                return;
            }
            final Field field = UiAttributeProps.publicPropField(child.getClass(), name);
            if (field == null) {
                return;
            }
            final String value = UiAttributeProps.resolveAttributeValue(rawValue, parent);
            UiAttributeProps.writePropField(field, child, value);
        });
    }
}