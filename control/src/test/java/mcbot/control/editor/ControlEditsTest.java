package mcbot.control.editor;

import static mcbot.control.editor.constant.ControlProtocol.*;
import static org.junit.Assert.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;

public class ControlEditsTest implements ControlEdits.Menu {
    private final UUID viewer = UUID.randomUUID();
    private final UUID request = UUID.randomUUID();
    private final ArrayDeque<Runnable> server = new ArrayDeque<>();
    private final List<Integer> replies = new ArrayList<>();
    private final CompletableFuture<Boolean> result = new CompletableFuture<>();
    private boolean allowed = true;
    private long now;
    private int resets;
    private int saves;
    private int expired;
    private final ControlEdits edits = new ControlEdits(this::session, ignored -> FAILED, server::add,
            Runnable::run, () -> {}, () -> now, () -> {
                resets++;
                return result;
            });

    private ControlEdits.Session session() {
        return new ControlEdits.Session(() -> new byte[]{1}, (data, active) -> {
            if (!Arrays.equals(data, new byte[]{1})) throw new RuntimeException();
            saves++;
            return new byte[]{2};
        });
    }

    @Test public void onlyAuthorizedNextAttemptCanStartResetAndOnlyServerDeliversIt() {
        edits.open(viewer, request, this);
        edits.save(viewer, request, 1, resetContext());
        server.remove().run();
        edits.save(UUID.randomUUID(), request, 1, resetContext());
        edits.save(viewer, UUID.randomUUID(), 1, resetContext());
        edits.save(viewer, request, 2, resetContext());
        assertEquals(0, resets);
        edits.save(viewer, request, 1, resetContext());
        edits.save(viewer, request, 1, resetContext());
        edits.save(viewer, request, 2, resetContext());
        edits.save(viewer, request, 2, new byte[]{1});
        assertEquals(1, resets);
        assertEquals(0, saves);
        result.complete(true);
        assertTrue(replies.isEmpty());
        server.remove().run();
        assertEquals(List.of(CONTEXT_RESET), replies);
        edits.save(viewer, request, 1, resetContext());
        edits.save(viewer, request, 2, new byte[]{1});
        server.remove().run();
        assertEquals(List.of(CONTEXT_RESET, SAVED), replies);
        assertEquals(1, resets);
        assertEquals(1, saves);
    }

    @Test public void alteredMarkerCannotResetAndErrorsNeverReportSuccess() {
        edits.open(viewer, request, this);
        server.remove().run();
        var requestBody = resetContext();
        edits.save(viewer, request, 1, Arrays.copyOf(requestBody, requestBody.length + 1));
        server.remove().run();
        assertEquals(0, resets);
        edits.save(viewer, request, 2, resetContext());
        result.completeExceptionally(new RuntimeException());
        server.remove().run();
        assertEquals(List.of(FAILED, FAILED), replies);
        assertEquals(1, resets);
        assertEquals(0, saves);
    }

    @Test public void expiredOrRevokedMenusCannotResetOrReceiveLateResults() {
        edits.open(viewer, request, this);
        server.remove().run();
        now += EDIT_TIMEOUT;
        edits.save(viewer, request, 1, resetContext());
        edits.open(viewer, request, this);
        server.remove().run();
        allowed = false;
        edits.save(viewer, request, 1, resetContext());
        assertEquals(2, expired);
        assertEquals(0, resets);
        allowed = true;
        edits.open(viewer, request, this);
        server.remove().run();
        edits.save(viewer, request, 1, resetContext());
        now += REQUEST_TIMEOUT;
        result.complete(true);
        server.remove().run();
        assertTrue(replies.isEmpty());
        assertEquals(3, expired);
    }

    @Test public void unconnectedHostFailsClosedWithoutSavingConfig() {
        var unavailable = new ControlEdits(this::session, ignored -> FAILED, Runnable::run,
                Runnable::run, () -> {}, () -> now);
        unavailable.open(viewer, request, this);
        unavailable.save(viewer, request, 1, resetContext());
        assertEquals(List.of(FAILED), replies);
        assertEquals(0, saves);
    }

    @Override public boolean allowed() { return allowed; }
    @Override public void show(byte[] view) {}
    @Override public void saved(int attempt, int code, byte[] fresh) {
        assertEquals(replies.size() + 1, attempt);
        if (code != SAVED) assertEquals(0, fresh.length);
        replies.add(code);
    }
    @Override public void expired() { expired++; }
    @Override public void reopen() { fail("unexpected return"); }
}
