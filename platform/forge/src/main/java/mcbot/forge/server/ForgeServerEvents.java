package mcbot.forge.server;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.server.event.ServerEvent;
import mcbot.platform.api.server.event.ServerReady;
import mcbot.platform.api.server.event.ServerStopping;

public final class ForgeServerEvents implements ServerEvents {
    private final List<ServerEventListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean readyPublished = new AtomicBoolean();
    private final AtomicBoolean stoppingPublished = new AtomicBoolean();

    @Override
    public void add(ServerEventListener listener) {
        listeners.add(listener);
    }

    @Override
    public void remove(ServerEventListener listener) {
        listeners.remove(listener);
    }

    /** Fires {@link ServerReady} at most once per server instance. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    public void publishServerReadyOnce() {
        if (!readyPublished.compareAndSet(false, true)) {
            return;
        }
        publish(new ServerReady());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    public void publishServerStoppingOnce() {
        if (stoppingPublished.compareAndSet(false, true)) publish(new ServerStopping());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    public void publish(@InfoParam(ParamTag.EVIDENCE) ServerEvent event) {
        for (ServerEventListener listener : listeners) {
            listener.onServerEvent(event);
        }
    }
}
