package mcbot.neoforge.ui;

import com.ldtteam.blockui.views.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import mcbot.platform.ui.UiHost;

final class NeoForgeUiHostState {
    private static final Map<UiHost, State> BY_HOST = new ConcurrentHashMap<>();

    static final class State {
        UiWindow window;
        View embedRoot;
        final List<UiHost> embeddedHosts = new ArrayList<>();
    }

    private NeoForgeUiHostState() {}

    static State state(UiHost host) {
        return BY_HOST.computeIfAbsent(host, ignored -> new State());
    }

    static State stateOrNull(UiHost host) {
        return BY_HOST.get(host);
    }

    static void clearWindow(UiHost host) {
        final State s = BY_HOST.get(host);
        if (s != null) {
            s.window = null;
        }
    }

    static void remove(UiHost host) {
        BY_HOST.remove(host);
    }
}