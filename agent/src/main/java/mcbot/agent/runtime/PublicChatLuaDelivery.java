package mcbot.agent.runtime;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.port.WorkDependencyRegister;
import mcbot.agent.runtime.domain.PublicChatReply;
import mcbot.agent.runtime.domain.PublicChatScript;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.tool.enums.PublicToolIssue;

/** A single validated reply, owned by the serial Agent worker. No waiting in a game or Lua callback. */
@RequiredArgsConstructor
final class PublicChatLuaDelivery {
    private final PublicChatLua lua;
    private final Executor serverThread;
    private final Consumer<String> reply;
    private final Consumer<String> notice;
    private final BooleanSupplier cancelled;
    private final StringBuilder spoken = new StringBuilder();
    private long deadline;

    boolean endedWork(String leaseId) {
        return lua != null && lua.endedWork(leaseId);
    }

    String deliver(
            PublicChatReply plan, boolean requireFeedback,
            List<String> progress, PublicActions actions,
            WorkDependencyRegister work, String playerEventId) {
        if (cancelled.getAsBoolean()) return "";
        spoken.append(String.join("\n", progress));
        int prefixLength = spoken.length();
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(QueryLimits.PUBLIC_SCRIPT_TIMEOUT_SECONDS);
        var scripts = plan.getScripts();
        List<CompletableFuture<LuaOutcome>> pending = List.of();
        PublicToolIssue missing = PublicToolIssue.UNKNOWN;
        try {
            var submitted = List.copyOf(lua.submitAll(scripts.stream().map(PublicChatScript::getSource).toList(), work, playerEventId));
            if (submitted.size() != scripts.size()) throw AgentException.invalidArgument("Missing script receipt");
            pending = submitted;
            // Leaving the world can race submission. The port is scoped to this chat's serial lane.
            if (cancelled.getAsBoolean()) {
                lua.cancelAll();
                return "";
            }
            int later = scripts.stream().mapToInt(PublicChatLuaDelivery::maxMessages).sum();
            speak(plan.getMessages(), later);
            boolean reported = false;
            for (int i = 0; i < scripts.size(); i++) {
                var script = scripts.get(i);
                later -= maxMessages(script);
                var outcome = await(pending.get(i));
                if (outcome == null) throw AgentException.invalidArgument("Missing script outcome");
                if (cancelled.getAsBoolean()) return "";
                var matching = script.getMessages().getOrDefault(outcome, List.of());
                if (matching.isEmpty() && outcome != LuaOutcome.SUCCESS) {
                    report(outcome == LuaOutcome.INTERRUPTED ? "脚本执行被中断。" : "脚本执行失败。");
                    reported = true;
                } else {
                    speak(matching, later);
                }
            }
            if (requireFeedback && spoken.length() == prefixLength && !reported) report("工具调用后未收到有效的结果说明。");
        } catch (InterruptedException interrupted) {
            missing = PublicToolIssue.INTERRUPTED;
            Thread.currentThread().interrupt();
            if (!cancelled.getAsBoolean()) lua.cancelAll();
        } catch (ExecutionException | TimeoutException | RuntimeException failure) {
            if (failure instanceof TimeoutException) missing = PublicToolIssue.TIMEOUT;
            if (!cancelled.getAsBoolean()) {
                lua.cancelAll();
                report("未能取得脚本执行结果。");
            }
        } finally {
            for (int i = 0; i < scripts.size(); i++) {
                actions.record("lua", pending.isEmpty() ? missing : outcome(pending.get(i), missing));
            }
        }
        return spoken.length() == prefixLength ? "" : spoken.toString();
    }

    private static PublicToolIssue outcome(
            CompletableFuture<LuaOutcome> receipt,
            PublicToolIssue missing) {
        try {
            var outcome = receipt.getNow(null);
            return outcome == null ? missing : switch (outcome) {
                case SUCCESS -> null;
                case INTERRUPTED -> PublicToolIssue.INTERRUPTED;
                case FAILED -> PublicToolIssue.FAILED;
            };
        } catch (CancellationException cancelled) {
            return PublicToolIssue.INTERRUPTED;
        } catch (CompletionException failure) {
            return failure.getCause() instanceof TimeoutException ? PublicToolIssue.TIMEOUT : PublicToolIssue.UNKNOWN;
        }
    }

    private static int maxMessages(PublicChatScript script) {
        return script.getMessages().values().stream().mapToInt(List::size).max().orElse(0);
    }

    private <T> T await(CompletableFuture<T> future) throws InterruptedException, ExecutionException, TimeoutException {
        return future.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
    }

    private void speak(
            List<String> messages, int later) throws InterruptedException, ExecutionException, TimeoutException {
        var previous = spoken.toString().lines().toList();
        messages = messages.stream().filter(line -> !previous.contains(line)).distinct()
                .limit(QueryLimits.MAX_PUBLIC_MESSAGES - previous.size()).toList();
        if (messages.isEmpty()) return;
        int remaining = QueryLimits.MAX_PUBLIC_REPLY_CODE_POINTS - 2 * later;
        if (!spoken.isEmpty()) remaining -= spoken.codePointCount(0, spoken.length()) + 1;
        String text = PublicChatQuery.limit(messages, remaining);
        String delivered = PublicChatPacing.deliver(text, reply, serverThread, cancelled);
        if (!delivered.isEmpty()) {
            if (!spoken.isEmpty()) spoken.append('\n');
            spoken.append(delivered);
        }
    }

    private void report(String message) {
        serverThread.execute(() -> {
            if (!cancelled.getAsBoolean()) notice.accept(message);
        });
    }
}
