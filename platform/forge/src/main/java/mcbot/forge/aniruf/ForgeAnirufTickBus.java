package mcbot.forge.aniruf;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufTickBus;
import mcbot.platform.api.aniruf.AnirufTickListener;

public final class ForgeAnirufTickBus implements AnirufTickBus {
    private final List<AnirufTickListener> listeners = new CopyOnWriteArrayList<>();

    @Override
    public void add(AnirufTickListener listener) {
        listeners.add(listener);
    }

    @Override
    public void remove(AnirufTickListener listener) {
        listeners.remove(listener);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void dispatch(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef aniruf, long worldTimeTicks) {
        for (AnirufTickListener listener : listeners) {
            listener.onTick(aniruf, worldTimeTicks);
        }
    }
}