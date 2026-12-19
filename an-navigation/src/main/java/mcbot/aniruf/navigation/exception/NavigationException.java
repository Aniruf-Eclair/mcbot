package mcbot.aniruf.navigation.exception;

import mcbot.common.exception.McbotException;

public final class NavigationException extends McbotException {
    public NavigationException(String message) {
        this("navigation.invalid_argument", message);
    }

    private NavigationException(String code, String message) {
        super(code, message);
    }

    public static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) {
            throw new NavigationException("navigation.cancelled", "Navigation calculation interrupted");
        }
    }
}
