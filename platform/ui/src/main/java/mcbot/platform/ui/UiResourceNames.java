package mcbot.platform.ui;

import java.util.Locale;
import mcbot.platform.ui.annotation.Ui;

/** Resolves {@code mcbot:gui/…xml} paths from {@link Ui} metadata and host class names. */
public final class UiResourceNames {
    private static final String NAMESPACE = "mcbot";
    private static final String GUI_PREFIX = "gui/";

    private UiResourceNames() {}

    public static String xmlResourceId(Class<?> hostClass, Ui ui) {
        return NAMESPACE + ":" + GUI_PREFIX + xmlFileName(hostClass, ui);
    }

    public static String xmlFileName(Class<?> hostClass, Ui ui) {
        final String raw = ui.value();
        if (raw != null && !raw.isBlank()) {
            return raw.endsWith(".xml") ? raw : raw + ".xml";
        }
        return pascalToSnake(simpleBaseName(hostClass)) + ".xml";
    }

    public static String simpleBaseName(Class<?> hostClass) {
        String name = hostClass.getSimpleName();
        if (name.endsWith("Screen")) {
            name = name.substring(0, name.length() - "Screen".length());
        } else if (name.endsWith("View")) {
            name = name.substring(0, name.length() - "View".length());
        }
        return name;
    }

    public static String pascalToSnake(String pascal) {
        if (pascal == null || pascal.isEmpty()) {
            return "";
        }
        return pascal.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}