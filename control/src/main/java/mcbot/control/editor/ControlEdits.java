package mcbot.control.editor;

import static mcbot.control.editor.constant.ControlProtocol.*;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;

/** Server-thread dialogue for one running world. Disk work has its own mod/task lane, independent of HTTP. */
@RequiredArgsConstructor
public final class ControlEdits implements AutoCloseable {
    /** Bound to the original player, connection and menu. Called only on the game thread. */
    public interface Menu {
        boolean allowed();
        void show(byte[] view);
        void saved(int attempt, int result, byte[] fresh);
        void expired();
        void reopen();
    }

    /** Created on the serial disk lane. Only safe views may leave a page handler. */
    @RequiredArgsConstructor
    public static final class Session {
        private final Supplier<byte[]> view;
        private final BiFunction<byte[], BooleanSupplier, byte[]> save;
    }

    private final Supplier<Session> sessions;
    private final ToIntFunction<RuntimeException> errors;
    private final Executor server;
    private final Executor disk;
    private final Runnable shutdown;
    private final LongSupplier clock;
    @NonNull private final Supplier<CompletionStage<Boolean>> reset;
    private final Map<UUID, Edit> edits = new HashMap<>();
    private boolean closed;

    public ControlEdits(Supplier<Session> sessions, ToIntFunction<RuntimeException> errors, Executor server,
                        Executor disk, Runnable shutdown, LongSupplier clock) {
        this(sessions, errors, server, disk, shutdown, clock, () -> CompletableFuture.completedFuture(false));
    }

    public void open(UUID viewer, UUID request, Menu menu) {
        if (closed || !menu.allowed()) return;
        var previous = edits.get(viewer);
        if (previous != null && current(previous)) return;
        var edit = new Edit(viewer, request, menu);
        edits.put(viewer, edit);
        disk.execute(() -> {
            if (!edit.active()) return;
            try {
                var snapshot = sessions.get();
                var view = snapshot.view.get();
                server.execute(() -> {
                    if (!current(edit)) return;
                    if (!validPayload(view)) {
                        expire(edit);
                        return;
                    }
                    edit.snapshot = snapshot;
                    edit.deadline = clock.getAsLong() + EDIT_TIMEOUT;
                    edit.menu.show(view);
                });
            } catch (RuntimeException unavailable) {
                server.execute(() -> expire(edit));
            }
        });
    }

    public void save(UUID viewer, UUID request, int attempt, byte[] changes) {
        var edit = edits.get(viewer);
        if (edit == null || !edit.request.equals(request) || !current(edit)
                || edit.snapshot == null || edit.saving || attempt <= 0 || attempt != edit.attempt + 1) return;
        edit.saving = true;
        edit.attempt = attempt;
        edit.deadline = clock.getAsLong() + REQUEST_TIMEOUT;
        if (isResetContext(changes)) {
            resetContext(edit);
            return;
        }
        var snapshot = edit.snapshot;
        disk.execute(() -> {
            if (!edit.active()) return;
            try {
                if (!validPayload(changes)) {
                    server.execute(() -> complete(edit, FAILED, new byte[0]));
                    return;
                }
                var fresh = snapshot.save.apply(changes, edit::active);
                server.execute(() -> complete(edit, SAVED, fresh));
            } catch (RuntimeException rejected) {
                int code = errors.applyAsInt(rejected);
                server.execute(() -> complete(edit, Math.max(FAILED, code), new byte[0]));
            }
        });
    }

    // Begin cancellation on the game thread while this exact menu is authorized. The chat owns disk I/O.
    private void resetContext(Edit edit) {
        try {
            reset.get().whenCompleteAsync((done, error) ->
                    complete(edit, error == null && Boolean.TRUE.equals(done) ? CONTEXT_RESET : FAILED, new byte[0]),
                    server);
        } catch (RuntimeException unavailable) {
            complete(edit, FAILED, new byte[0]);
        }
    }

    private void complete(Edit edit, int result, byte[] fresh) {
        if (!current(edit)) return;
        if (result == SAVED && !validPayload(fresh)) {
            expire(edit);
            return;
        }
        edit.saving = false;
        edit.deadline = clock.getAsLong() + EDIT_TIMEOUT;
        edit.menu.saved(edit.attempt, result, fresh);
    }

    public void exit(UUID viewer, UUID request, boolean reopen) {
        var edit = edits.get(viewer);
        if (edit == null || !edit.request.equals(request) || !current(edit)) return;
        edits.remove(viewer);
        boolean mayReturn = reopen && !edit.saving && edit.snapshot != null;
        var menu = edit.retire();
        if (mayReturn) menu.reopen();
    }

    /** A logout can retire a waiting write before the next server tick. */
    public void disconnect(UUID viewer) {
        var edit = edits.remove(viewer);
        if (edit != null) edit.retire();
    }

    public void tick() {
        if (edits.isEmpty()) return;
        Iterator<Edit> iterator = edits.values().iterator();
        while (iterator.hasNext()) {
            var edit = iterator.next();
            if (edit.valid()) continue;
            iterator.remove();
            edit.retire().expired();
        }
    }

    private boolean current(Edit edit) {
        if (edit.retired) return false;
        if (edit.valid()) return true;
        expire(edit);
        return false;
    }

    private void expire(Edit edit) {
        if (!edits.remove(edit.viewer, edit)) return;
        edit.retire().expired();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        edits.values().forEach(Edit::retire);
        edits.clear();
        shutdown.run();
    }

    @RequiredArgsConstructor
    private final class Edit {
        final UUID viewer;
        final UUID request;
        @NonNull Menu menu;
        volatile long deadline = clock.getAsLong() + REQUEST_TIMEOUT;
        Session snapshot;
        int attempt;
        boolean saving;
        volatile boolean retired;

        // The worker checks only cancellation and elapsed time, never the player or world.
        boolean active() {
            return !retired && clock.getAsLong() - deadline < 0;
        }

        boolean valid() {
            return active() && menu.allowed();
        }

        Menu retire() {
            retired = true;
            var original = menu;
            menu = null;
            snapshot = null;
            return original;
        }
    }
}
