package mcbot.forge.interact;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.interact.InteractEvents;
import mcbot.platform.api.interact.InteractListener;
import mcbot.platform.api.interact.event.InteractEvent;

public final class ForgeInteractEvents implements InteractEvents {
    private final List<InteractListener> listeners = new CopyOnWriteArrayList<>();

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    @Override
    public void add(InteractListener listener) {
        listeners.add(listener);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    @Override
    public void remove(InteractListener listener) {
        listeners.remove(listener);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public void publish(@InfoParam(ParamTag.EVIDENCE) InteractEvent event) {
        for (InteractListener listener : listeners) {
            listener.onInteract(event);
        }
    }
}