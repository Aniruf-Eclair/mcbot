package mcbot.platform.ui;

public final class UiFieldParsing {
    private UiFieldParsing() {}

    public static int parseIntOrDefault(final String text, final int previous, final int emptyDefault) {
        if (text == null || text.isBlank()) {
            return emptyDefault;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (final NumberFormatException ignored) {
            return previous;
        }
    }

    public static Integer parseIntegerOrNull(final String text, final Integer previous) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(text.trim());
        } catch (final NumberFormatException ignored) {
            return previous;
        }
    }
}