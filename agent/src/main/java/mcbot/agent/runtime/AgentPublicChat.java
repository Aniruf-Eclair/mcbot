package mcbot.agent.runtime;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import mcbot.agent.AgentHost;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatPlayerPlacement;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.CatalogQueryModelClient;
import mcbot.agent.provider.ChatCompletions;
import mcbot.agent.provider.ProviderResolver;
import mcbot.agent.provider.domain.TokenUsage;
import mcbot.agent.provider.enums.ProviderFailure;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.runtime.port.PublicChatUsage;
import mcbot.agent.session.PublicChatLifecycle;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.tool.enums.PublicToolIssue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Resolve model and tools, run one public query and publish only while its session is current. */
public final class AgentPublicChat implements EnvironmentQueryChannel, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AgentPublicChat.class);
    private final AgentHost host;
    private final Executor serverThread;
    private final Consumer<String> reply;
    private final Consumer<String> notice;
    private final Function<ToolPolicyParam, QueryTools> tools;
    private final PublicChatLua lua;
    private final Supplier<PublicChatSelfResult> self;
    private final PublicChatLifecycle lifecycle;
    private final PublicChatUsage meter;
    private ChatCompletions completions;

    public AgentPublicChat(AgentHost host, Executor serverThread, Consumer<String> reply, Consumer<String> notice) {
        this(host, serverThread, reply, notice, policy -> new QueryTools(null, null));
    }

    public AgentPublicChat(AgentHost host, Executor serverThread, Consumer<String> reply, Consumer<String> notice,
                           Function<ToolPolicyParam, QueryTools> tools) {
        this(host, serverThread, reply, notice, tools, null);
    }

    public AgentPublicChat(AgentHost host, Executor serverThread, Consumer<String> reply, Consumer<String> notice,
                           Function<ToolPolicyParam, QueryTools> tools, PublicChatLua lua) {
        this(host, serverThread, reply, notice, tools, lua, null, null);
    }

    public AgentPublicChat(AgentHost host, Executor serverThread, Consumer<String> reply, Consumer<String> notice,
                           Function<ToolPolicyParam, QueryTools> tools, PublicChatLua lua,
                           Supplier<PublicChatSelfResult> self, PublicChatUsage meter) {
        this.host = host;
        this.serverThread = serverThread;
        this.reply = reply;
        this.notice = notice;
        this.tools = tools;
        this.lua = lua;
        this.self = self;
        this.meter = meter;
        lifecycle = new PublicChatLifecycle(host, lua);
    }

    public void activate() {
        lifecycle.activate();
    }

    public void silence() {
        lifecycle.silence();
    }

    @Override
    public long generation() {
        return lifecycle.generation();
    }

    @Override
    public boolean busy() {
        return lifecycle.busy();
    }

    @Override
    public CompletionStage<EnvironmentQueryOutcome> submit(QueryTrigger trigger) {
        if (trigger == null || trigger.getTriggerId() == null || trigger.getTriggerId().isBlank()) {
            return CompletableFuture.completedFuture(EnvironmentQueryOutcome.REJECTED);
        }
        if (lifecycle.isClosed() || !lifecycle.isActive()) {
            return CompletableFuture.completedFuture(EnvironmentQueryOutcome.REJECTED);
        }
        if (trigger.getExpiresTick() > 0 && trigger.getObservedTick() >= trigger.getExpiresTick()) {
            return CompletableFuture.completedFuture(EnvironmentQueryOutcome.EXPIRED);
        }
        var future = new CompletableFuture<EnvironmentQueryOutcome>();
        var token = new Object();
        var admission = lifecycle.submitQuery(token, new PublicChatLifecycle.QueryTask() {
            @Override
            public void run(long ticket, BooleanSupplier environmentCancelled) {
                future.complete(respondEnvironment(ticket, trigger, environmentCancelled));
            }

            @Override
            public void unavailable() {
                future.complete(EnvironmentQueryOutcome.REJECTED);
            }

            @Override
            public void cancelled() {
                future.complete(EnvironmentQueryOutcome.ABORTED);
            }
        });
        if (admission == PublicChatLifecycle.QueryAdmission.BUSY) {
            future.complete(EnvironmentQueryOutcome.BUSY);
        } else if (admission == PublicChatLifecycle.QueryAdmission.REJECTED) {
            future.complete(EnvironmentQueryOutcome.REJECTED);
        }
        return future;
    }

    @Override
    public void onSettled(Runnable listener) {
        if (listener == null) return;
        lifecycle.onSettled(() -> {
            Runnable deliver = () -> {
                try {
                    listener.run();
                } catch (RuntimeException error) {
                    LOG.warn("Agent settled listener failed ({})", error.getClass().getSimpleName());
                }
            };
            if (serverThread == null) {
                deliver.run();
                return;
            }
            try {
                serverThread.execute(deliver);
            } catch (RejectedExecutionException rejected) {
                deliver.run();
            }
        });
    }

    public CompletionStage<Boolean> resetContext() {
        return lifecycle.resetContext();
    }

    /** Explicit view of this public chat as the generic environment-trigger channel. */
    public EnvironmentQueryChannel environmentChannel() {
        return this;
    }

    public void submit(String playerName,
            String text) {
        submit(playerName, text, null);
    }

    public void submit(String playerName,
            String text,
            UUID playerUuid) {
        submit(playerName, text, playerUuid, null);
    }

    public void submit(
            String playerName,
            String text,
            UUID playerUuid,
            PublicChatPlayerPlacement placement) {
        if (playerName.isBlank() || text.isBlank() || text.stripLeading().startsWith("/")) return;
        if (lifecycle.isClosed()) return;
        long ticket = lifecycle.generation();
        String stamped = PublicChatProjection.stampPlayerLine(playerName, text, placement);
        var prewritten = prewrite(stamped, playerUuid);
        lifecycle.submit(ticket, () -> respond(ticket, stamped, playerUuid, prewritten),
                () -> send(ticket, notice, "当前世界的对话目录不可用，请检查存档权限。"));
    }

    /** The transcript line is durable before the serial lane reaches this turn. */
    private TranscriptEntry prewrite(String stamped, UUID playerUuid) {
        if (!host.isActive()) return null;
        try {
            return host.workspace().transcript().appendPublic(
                    new Message(UUID.randomUUID().toString(), "user", List.of(new TextBlock(stamped))), playerUuid);
        } catch (IOException | RuntimeException error) {
            LOG.warn("Agent public chat could not prewrite player line ({})",
                    error.getClass().getSimpleName());
            return null;
        }
    }

    private void respond(long ticket, String message,
            UUID playerUuid, TranscriptEntry prewritten) {
        AgentCatalogDocument catalog;
        AgentProvider provider;
        long revision = meter == null ? 0 : meter.getRevision();
        Consumer<TokenUsage> usage;
        try {
            catalog = host.catalog().load();
            usage = meter == null ? null : meter.observe(revision, catalog);
            provider = ProviderResolver.resolve(catalog).getProvider();
        } catch (RuntimeException error) {
            LOG.warn("Check mcbot-data/agent_catalog.json default_provider and its api_key, base_url and model");
            send(ticket, notice, "模型配置不可用，请服主检查 mcbot-data/agent_catalog.json。请勿在公屏发送密钥。");
            return;
        }

        String text;
        try {
            var session = lifecycle.session();
            if (completions == null) completions = new ChatCompletions();
            var policy = PublicChatQuery.policy(message);
            var bound = tools.apply(policy);
            var snapshot = sampleSelf(ticket);
            if (ticket != lifecycle.generation()) return;
            var result = QueryLoop.run(QueryOptions.builder()
                    .catalog(catalog)
                    .modelClient(new CatalogQueryModelClient(catalog, completions))
                    .transcript(host.workspace().transcript())
                    .userText(message)
                    .playerUuid(playerUuid)
                    .prewrittenUser(prewritten)
                    .self(snapshot)
                    .publicChat(true)
                    .publicSession(session)
                    .publicProgress(line -> pacedReply(ticket, line))
                    .publicUsage(usage)
                    .luaDelivery(lua == null ? null : new PublicChatLuaDelivery(
                            lua, serverThread, reply, notice, () -> ticket != lifecycle.generation()))
                    .chatConfig(host.chatConfig())
                    .toolPolicy(policy)
                    .modelTools(bound.getSelection() == null ? List.of() : bound.getSelection().getTools())
                    .toolExecutor(bound.getExecutor())
                    .localTools(bound.getLocalTools())
                    .aborted(() -> ticket != lifecycle.generation())
                    .build());
            if (result.getReason() == QueryTerminalReason.ABORTED
                    || result.getPublicReplyType() == PublicChatReplyType.SCRIPT) return;
            text = result.getAssistantText();
            if (result.getPublicReplyType() == PublicChatReplyType.MESSAGE
                    && text != null && !text.isBlank()) {
                return;
            }
            if (result.getPublicToolIssue() != null) {
                send(ticket, notice, PublicActions.notice(result));
                return;
            }
            if (result.getPublicReplyType() == PublicChatReplyType.INVALID) {
                send(ticket, notice, switch (result.getPublicReplyFormat()) {
                    case EMPTY -> "模型没有返回文字，请再试一次。";
                    case BLOCKED -> "模型回复包含不适合公屏的格式，已拦截。";
                    default -> "模型的发言标签格式有误，未发送。";
                });
                return;
            }
        } catch (IOException | RuntimeException error) {
            if (ticket != lifecycle.generation()) return;
            send(ticket, notice, failureMessage(provider, error, LOG::warn));
            return;
        }
        send(ticket, notice, "模型没有返回文字，请再试一次。");
    }

    private EnvironmentQueryOutcome respondEnvironment(
            long ticket, QueryTrigger trigger, BooleanSupplier environmentCancelled) {
        AgentCatalogDocument catalog;
        AgentProvider provider;
        long revision = meter == null ? 0 : meter.getRevision();
        Consumer<TokenUsage> usage;
        try {
            catalog = host.catalog().load();
            usage = meter == null ? null : meter.observe(revision, catalog);
            provider = ProviderResolver.resolve(catalog).getProvider();
        } catch (RuntimeException error) {
            if (ticket != lifecycle.generation() || environmentCancelled.getAsBoolean()) {
                return EnvironmentQueryOutcome.ABORTED;
            }
            LOG.warn("Check mcbot-data/agent_catalog.json default_provider and its api_key, base_url and model");
            send(ticket, notice, "模型配置不可用，请服主检查 mcbot-data/agent_catalog.json。请勿在公屏发送密钥。");
            return EnvironmentQueryOutcome.FAILED;
        }

        try {
            var session = lifecycle.session();
            if (completions == null) completions = new ChatCompletions();
            var policy = ToolCatalog.PUBLIC_CHAT;
            var bound = tools.apply(policy);
            var snapshot = sampleSelf(ticket);
            if (ticket != lifecycle.generation() || environmentCancelled.getAsBoolean()) {
                return EnvironmentQueryOutcome.ABORTED;
            }
            var result = QueryLoop.run(QueryOptions.builder()
                    .catalog(catalog)
                    .modelClient(new CatalogQueryModelClient(catalog, completions))
                    .transcript(host.workspace().transcript())
                    .userText(trigger.getReason() == null ? "" : trigger.getReason())
                    .playerUuid(null)
                    .self(snapshot)
                    .publicChat(true)
                    .environmentTrigger(trigger)
                    .publicSession(session)
                    .publicProgress(line -> pacedReply(ticket, line))
                    .publicUsage(usage)
                    .luaDelivery(lua == null ? null : new PublicChatLuaDelivery(
                            lua, serverThread, reply, notice, () -> ticket != lifecycle.generation()))
                    .chatConfig(host.chatConfig())
                    .toolPolicy(policy)
                    .modelTools(bound.getSelection() == null ? List.of() : bound.getSelection().getTools())
                    .toolExecutor(bound.getExecutor())
                    .localTools(bound.getLocalTools())
                    .aborted(() -> ticket != lifecycle.generation() || environmentCancelled.getAsBoolean())
                    .build());
            if (ticket != lifecycle.generation() || environmentCancelled.getAsBoolean()
                    || result.getReason() == QueryTerminalReason.ABORTED) {
                return EnvironmentQueryOutcome.ABORTED;
            }
            if (result.getPublicReplyType() == PublicChatReplyType.SCRIPT) {
                return result.getAssistantText() != null && !result.getAssistantText().isBlank()
                        ? EnvironmentQueryOutcome.REPLIED : EnvironmentQueryOutcome.FAILED;
            }
            if (result.getPublicToolIssue() != null) {
                send(ticket, notice, PublicActions.notice(result));
                return EnvironmentQueryOutcome.FAILED;
            }
            if (result.getPublicReplyType() == PublicChatReplyType.MESSAGE
                    && result.getAssistantText() != null && !result.getAssistantText().isBlank()) {
                return EnvironmentQueryOutcome.REPLIED;
            }
            if (result.getPublicReplyType() == PublicChatReplyType.INVALID) {
                send(ticket, notice, switch (result.getPublicReplyFormat()) {
                    case EMPTY -> "模型没有返回文字，请再试一次。";
                    case BLOCKED -> "模型回复包含不适合公屏的格式，已拦截。";
                    default -> "模型的发言标签格式有误，未发送。";
                });
                return EnvironmentQueryOutcome.FAILED;
            }
        } catch (IOException | RuntimeException error) {
            if (ticket != lifecycle.generation() || environmentCancelled.getAsBoolean()) {
                return EnvironmentQueryOutcome.ABORTED;
            }
            send(ticket, notice, failureMessage(provider, error, LOG::warn));
            return EnvironmentQueryOutcome.FAILED;
        }
        send(ticket, notice, "模型没有返回文字，请再试一次。");
        return EnvironmentQueryOutcome.FAILED;
    }

    /** Sample after dequeue, never while another turn is waiting for the model. Only this worker waits. */
    private PublicChatSelfResult sampleSelf(long ticket) {
        if (self == null || ticket != lifecycle.generation()) return null;
        var read = new FutureTask<>(() -> ticket == lifecycle.generation() ? self.get() : null);
        try {
            serverThread.execute(read);
            return read.get(QueryLimits.PUBLIC_SELF_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException | RejectedExecutionException unavailable) {
            return new PublicChatSelfResult(PublicChatBinding.UNAVAILABLE);
        } finally {
            read.cancel(false);
        }
    }

    static String failureMessage(AgentProvider provider,
            Exception error, Consumer<String> warn) {
        if (error instanceof AgentException agent && AgentException.NO_PUBLIC_TOOLS.equals(agent.getCode())) {
            return PublicToolIssue.NO_TOOLS.getNotice();
        }
        if (error instanceof AgentException agent && AgentException.PROTECTED_CONTEXT_OVERFLOW.equals(agent.getCode())) {
            return "当前工作所需的上下文超过模型输入容量，本次请求已暂停。";
        }
        // The raw exception (including its cause) can contain credentials or conversation text.
        var failure = ProviderFailure.classify(provider, error);
        Integer status = error instanceof AgentException agent ? agent.getHttpStatus() : null;
        warn.accept("Agent public chat failed (provider=" + provider.id() + ", reason=" + failure
                + (status == null ? "" : ", http_status=" + status) + ")");
        String advice = switch (failure) {
            case INVALID_REQUEST -> "请求格式或参数有误，请服主检查模型和接口配置。";
            case AUTHENTICATION -> "身份验证失败，请服主检查 API 密钥。请勿在公屏发送密钥。";
            case FORBIDDEN -> "访问被拒绝，请服主检查模型访问权限。";
            case INSUFFICIENT_BALANCE -> "DeepSeek 账户余额不足，请服主充值或切换模型供应商。";
            case PAYMENT_REQUIRED -> "模型服务要求付费，请服主检查账户计费状态。";
            case RATE_LIMITED -> "模型服务限流，请稍后重试。";
            case TIMEOUT -> "模型服务响应超时，请稍后重试。";
            case SERVICE_ERROR -> "模型服务暂时不可用，请稍后重试。";
            case NETWORK -> "无法连接模型服务，请服主检查网络和服务地址。";
            case UNKNOWN -> "请稍后重试或请服主检查模型配置。";
        };
        return "模型请求失败" + (status == null ? "" : "（HTTP " + status + "）") + "，" + advice;
    }

    private void pacedReply(long ticket, String text) {
        if (ticket != lifecycle.generation()) return;
        try {
            PublicChatPacing.deliver(text, reply, serverThread, () -> ticket != lifecycle.generation());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void send(long ticket, Consumer<String> channel, String text) {
        if (ticket != lifecycle.generation()) return;
        serverThread.execute(() -> {
            for (String line : text.split("\n")) {
                if (ticket != lifecycle.generation()) return;
                channel.accept(line);
            }
        });
    }

    @Override
    public void close() {
        lifecycle.close();
    }
}
