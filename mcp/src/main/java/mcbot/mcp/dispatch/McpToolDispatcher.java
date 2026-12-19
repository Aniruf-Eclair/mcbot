package mcbot.mcp.dispatch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.port.ToolCatalogSource;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.annotation.McpTool.ResultFormat;
import mcbot.common.compat.ToolArgumentCorrection;
import mcbot.common.http.ReflectiveTool;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.tool.ToolThread;
import mcbot.common.exception.McbotExceptions;
import mcbot.mcp.compat.McpArgumentCompatibility;
import mcbot.mcp.compat.McpArgumentRecovery;
import mcbot.mcp.compat.McpNameCompatibility;
import mcbot.mcp.dispatch.port.ModelResultOrder;
import mcbot.mcp.dispatch.port.ModelResultView;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.registry.McpToolRegistry.Entry;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.rpc.McpRpcHandler.ToolReply;
import mcbot.mcp.wire.McpToolError;
import mcbot.mcp.wire.ModJson;
import mcbot.task.TaskCalls;
import org.slf4j.LoggerFactory;

/** A world-local catalog and dispatcher for a single command authority. */
public final class McpToolDispatcher implements McpController.Tools, ToolCatalogSource, AutoCloseable {
    private static final int MAX_ARGUMENT_ISSUES = 16;
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(McpToolDispatcher.class);

    public interface Session {
        <T> CompletableFuture<T> submit(Supplier<T> operation);
        Executor worker();
    }

    private static final class Publication {
        final McpToolRegistry registry;
        final ToolCatalogSnapshot snapshot;

        Publication(McpToolRegistry registry, String epoch, long revision) {
            this.registry = registry;
            this.snapshot = new ToolCatalogSnapshot(epoch, revision, registry.worldDefinitions());
        }

        JsonObject inputSchema(Entry entry, ToolSelection selection) {
            if (selection == null) return entry.schema().getAsJsonObject("inputSchema");
            var definition = selection.getTools().stream().filter(tool -> tool.getName().equals(entry.meta().name()))
                    .findFirst().orElseThrow(McpException::toolUnavailable);
            return ModJson.toTree(definition.getInputSchema()).getAsJsonObject();
        }
    }

    private final String epoch = UUID.randomUUID().toString();
    private final Session session;
    private volatile Publication current;
    private long revision;
    private boolean closed;

    public McpToolDispatcher(McpToolRegistry registry, Session session) {
        this.session = session;
        this.current = new Publication(registry, epoch, ++revision);
    }

    /** A failed rebuild also revokes execution. Previously issued descriptions remain readable. */
    public synchronized void refresh(Supplier<McpToolRegistry> rebuild) {
        if (closed) throw McpException.invalidState("Tool catalog closed");
        try {
            current = new Publication(rebuild.get(), epoch, ++revision);
        } catch (RuntimeException error) {
            current = null;
            throw McpException.invalidState("Cannot refresh tool catalog", error);
        }
    }

    @Override public synchronized void close() {
        closed = true;
        current = null;
    }

    private Publication active() {
        var publication = current;
        if (publication == null) throw McpException.invalidState("Tool catalog unavailable");
        return publication;
    }

    @Override public ToolCatalogSnapshot snapshot() { return active().snapshot; }

    @Override public JsonArray catalog() { return active().registry.catalog(); }

    /** Snapshot identity binds both epoch and revision, even across same-name worlds. */
    public ToolReply callModel(ToolSelection selection, String name, Map<String, ?> arguments) {
        return callModel(selection, name, arguments, ignored -> {});
    }

    /** Report only the name resolved by this dispatch, after the snapshot and visibility checks. */
    public ToolReply callModel(ToolSelection selection, String name,
                               Map<String, ?> arguments, Consumer<String> resolvedName) {
        return callModel(selection, name, arguments, resolvedName, null);
    }

    public ToolReply callModel(ToolSelection selection, String name, Map<String, ?> arguments,
                               Consumer<String> resolvedName, ModelResultOrder order) {
        return invokeModel(selection, name, arguments, resolvedName, null, order == null ? null :
                (method, explicit, value, snapshot) -> method.isAnnotationPresent(InfoMethod.class)
                        ? ModJson.toTree(value, snapshot, order.order(method, explicit, value)) : null);
    }

    /** Apply a model-only projection after normal execution, without sharing the tool's writable scope. */
    public ToolReply callModelView(ToolSelection selection, String name, Map<String, ?> arguments,
                                   Consumer<String> resolvedName, ModelResultView view) {
        return invokeModel(selection, name, arguments, resolvedName, null, projection(view, false));
    }

    /** Host policy only. Tool arguments and RPC callers cannot select this display authority. */
    public ToolReply callTrustedModelView(ToolSelection selection, String name, Map<String, ?> arguments,
                                          Consumer<String> resolvedName, ModelResultView view) {
        return callTrustedModelView(selection, name, arguments, resolvedName, view, null);
    }

    /** Host-supplied participant, independent of JSON arguments, aliases and model projections. */
    @InfoMethod({MethodTag.CAPABILITY, MethodTag.PLAYER, MethodTag.OUTCOME})
    public ToolReply callTrustedModelView(ToolSelection selection, String name, Map<String, ?> arguments,
            Consumer<String> resolvedName, ModelResultView view,
            @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player) {
        return invokeModel(selection, name, arguments, resolvedName, player, projection(view, true));
    }

    private static ModelWriter projection(ModelResultView view, boolean trusted) {
        if (view == null) return null;
        return (method, explicit, value, snapshot) -> {
            if (!trusted && !method.isAnnotationPresent(InfoMethod.class)) return null;
            var additions = new ArrayList<ResultAppend>(1);
            var lists = view.project(method, explicit, value, additions::add);
            if (lists == null || additions.size() > 1) return null;
            var addition = additions.isEmpty() ? null : Objects.requireNonNull(additions.get(0));
            return trusted ? ModJson.trustedModelTree(value, snapshot, lists, addition)
                    : ModJson.modelTree(value, snapshot, lists, addition);
        };
    }

    @FunctionalInterface
    private interface ModelWriter {
        JsonElement tree(Method method, IntFunction<String> explicit, Object value, ResultAppendScope.Snapshot snapshot);
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.PLAYER, MethodTag.OUTCOME})
    private ToolReply invokeModel(ToolSelection selection, String name, Map<String, ?> arguments,
            Consumer<String> resolvedName, @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player,
            ModelWriter writer) {
        var publication = active();
        if (selection == null || publication.snapshot != selection.getSnapshot())
            throw McpException.invalidState("Stale tool catalog");
        var eligible = selection.getTools().stream()
                .map(tool -> publication.registry.find(tool.getName())).toList();
        var requested = publication.registry.resolveMcpCall(name, eligible);
        if (requested == null) throw McpException.toolUnavailable();
        resolvedName.accept(requested.meta().name());
        var reply = dispatch(publication, requested.forPlayer(player), ModJson.toTree(arguments), null, selection, writer);
        requireCurrent(publication);
        return reply;
    }

    private void requireCurrent(Publication publication) {
        if (current != publication) throw McpException.invalidState("Stale tool catalog");
    }

    @Override public ToolReply call(JsonObject params, String written, JsonElement id) {
        var publication = active();
        var requested = publication.registry.resolveMcpCall(written);
        var supplied = params.has("arguments") ? params.get("arguments") : new JsonObject();
        return dispatch(publication, requested, supplied, id, null, null);
    }

    private ToolReply dispatch(Publication publication, Entry entry, JsonElement supplied, JsonElement id,
                               ToolSelection selection, ModelWriter writer) {
        boolean model = selection != null;
        var result = new JsonObject();
        var item = new JsonObject();
        item.addProperty("type", "text");
        try (var scope = new ResultAppendScope()) {
            if (entry == null) throw McpException.invalidArgument("Unknown tool");
            var schema = publication.inputSchema(entry, selection);
            if (model && supplied instanceof JsonObject raw) rejectHiddenFields(entry, schema, raw);
            var explicit = normalize(schema, supplied);
            var args = explicit;
            JsonArray issues = null;
            if (entry.target() instanceof McpArgumentRecovery recovery) {
                args = args.deepCopy();
                issues = recover(recovery, schema, supplied, args);
            }
            if (!ToolArgumentCorrection.accepts(schema, args))
                throw McpException.invalidArgument("Invalid arguments for " + entry.meta().name());
            var value = execute(publication, entry, args, model, scope);
            var attachments = scope.freeze();
            JsonElement projected = model && writer != null && current == publication
                    && entry.meta().resultFormat() == ResultFormat.JSON
                    ? modelTree(writer, entry, schema, explicit, args, value, attachments) : null;
            writeResult(entry.meta().resultFormat(), value, item, issues, attachments, projected);
        } catch (RuntimeException | ExecutionException | TimeoutException | InterruptedException err) {
            var format = entry == null ? ResultFormat.JSON : entry.meta().resultFormat();
            McpToolError.from(format, err).write(result, item);
            // Public model requests have their own redacted diagnostic. Exception chains may contain arguments.
            if (!model) McbotExceptions.log(LOG, "MCBot MCP id=" + id + " tool=" +
                    (entry == null ? "unknown" : entry.meta().name()) + " failed", err);
            if (err instanceof InterruptedException) Thread.currentThread().interrupt();
        }
        var content = new JsonArray();
        content.add(item);
        result.add("content", content);
        return new ToolReply(result, null);
    }

    /** Called on the dispatching thread only, after the ticket completes. Never re-run a binder. */
    private static JsonElement modelTree(ModelWriter writer, Entry entry, JsonObject schema,
                                         JsonObject explicit, JsonObject args, Object value,
                                         ResultAppendScope.Snapshot snapshot) {
        var method = entry.method();
        if (value == null || value instanceof Future<?>) return null;
        try {
            var parameters = method.getParameters();
            var visible = schema.getAsJsonObject("properties");
            return writer.tree(method, index -> {
                if (index < 0 || index >= parameters.length || parameters[index].getType() != String.class) return null;
                String key = ReflectiveTool.snakeCase(parameters[index].getName());
                var input = explicit.get(key);
                return visible != null && visible.has(key) && input != null && input.isJsonPrimitive()
                        && input.getAsJsonPrimitive().isString() && input.equals(args.get(key))
                        ? input.getAsString() : null;
            }, value, snapshot);
        } catch (RuntimeException unavailable) {
            LOG.debug("Model result view unavailable");
            return null;
        }
    }

    private static JsonArray recover(McpArgumentRecovery recovery, JsonObject schema, JsonElement supplied, JsonObject args) {
        var properties = schema.getAsJsonObject("properties");
        if (properties == null || !properties.keySet().containsAll(args.keySet()))
            throw McpException.invalidArgument("Unexpected tool argument");
        var issues = new JsonArray();
        // Compare canonical top-level fields to avoid echoing user-supplied names or values.
        if (supplied instanceof JsonObject original) {
            for (var key : args.keySet()) {
                if (!args.get(key).equals(original.get(key))) report(issues, key, "CORRECTED");
            }
        }
        recovery.recoverArguments(args, (field, reason) -> {
            if (properties.has(field)) report(issues, field, reason);
        });
        return issues;
    }

    private static void report(JsonArray issues, String field, String reason) {
        if (issues.size() >= MAX_ARGUMENT_ISSUES) return;
        var issue = new JsonObject();
        issue.addProperty("field", field);
        issue.addProperty("reason", reason);
        if (!issues.contains(issue)) issues.add(issue);
    }

    private static JsonObject normalize(JsonObject schema, JsonElement supplied) {
        var normalized = McpArgumentCompatibility.normalize(schema, supplied, McpException::invalidArgument, field -> {});
        if (normalized instanceof JsonObject args) return args;
        throw McpException.invalidArgument("Expected tool arguments object");
    }

    /** An excluded key must never be interpreted as a typo in a visible field. */
    private static void rejectHiddenFields(Entry entry, JsonObject projected, JsonObject raw) {
        var all = entry.schema().getAsJsonObject("inputSchema").getAsJsonObject("properties");
        var visible = projected.getAsJsonObject("properties");
        if (all == null || visible != null && visible.size() == all.size()) return;
        for (String key : raw.keySet()) {
            var candidates = McpNameCompatibility.fields(key, all.keySet()).candidates();
            if (candidates.stream().anyMatch(field -> visible == null || !visible.has(field)))
                throw McpException.invalidArgument("Unexpected model argument");
        }
    }

    private Object execute(Publication publication, Entry registered, JsonObject args, boolean model,
                           ResultAppendScope scope)
            throws InterruptedException, ExecutionException, TimeoutException {
        if (session == null) throw McpException.invalidState("No companion in world");
        var entry = registered.withAppendScope(scope);
        boolean worker = entry.meta().thread() == ToolThread.WORKER;
        boolean awaitTicket = !worker || registered.needsAppendScope();
        // Register cancellation inside the supplier so a ticket returned after abandonment is stopped too.
        var abandoned = new CompletableFuture<Void>();
        CompletableFuture<Object> submission;
        if (worker) {
            submission = TaskCalls.after(CompletableFuture.completedFuture(null), session.worker(), () -> {
                requireCurrent(publication);
                var result = model ? publication.registry.invokeGuarded(entry, args) : entry.invoke(args, ModJson.toMap(args));
                if (awaitTicket && result instanceof CompletableFuture<?> async)
                    abandoned.thenRun(() -> async.cancel(false));
                return result;
            });
        } else {
            submission = session.submit(() -> {
                requireCurrent(publication);
                try {
                    var result = publication.registry.invokeGuarded(entry, args);
                    if (result instanceof CompletableFuture<?> async) abandoned.thenRun(() -> async.cancel(false));
                    return result;
                } catch (IOException io) {
                    throw new java.io.UncheckedIOException(io);
                }
            });
        }
        try {
            Object value = worker ? submission.get() : submission.get(5, TimeUnit.SECONDS);
            if (awaitTicket && value instanceof CompletableFuture<?> async) value = awaitResult(async);
            return value;
        } catch (TimeoutException | InterruptedException | RuntimeException unavailable) {
            submission.cancel(false);
            abandoned.complete(null);
            throw unavailable;
        }
    }

    private static Object awaitResult(CompletableFuture<?> future)
            throws InterruptedException, ExecutionException, TimeoutException {
        var timed = future instanceof McpTool.ResultFuture<?> ticket ? ticket : null;
        long timeoutMs = 5000 + (timed == null ? 0 : timed.additionalWaitMs);
        if (timed == null || timed.progress == null || timeoutMs <= 0 || future.isDone())
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);

        // Block on the original ticket. A marker already present at the start cannot renew the wait.
        long previous = Math.max(0, timed.progress.getAsLong());
        while (true) {
            try {
                return future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException expired) {
                long current = timed.progress.getAsLong();
                if (current <= previous) throw expired;
                previous = current;
            }
        }
    }

    private static void writeResult(ResultFormat format, Object value, JsonObject item, JsonArray issues,
                                    ResultAppendScope.Snapshot attachments, JsonElement projected) {
        if (format == ResultFormat.JSON) {
            var tree = projected == null ? ModJson.toTree(value, attachments) : projected;
            if (issues != null && !issues.isEmpty() && tree instanceof JsonObject object) {
                if (object.get("issues") instanceof JsonArray existing) existing.addAll(issues);
                else if (!object.has("issues")) object.add("issues", issues);
            }
            item.addProperty("text", tree.toString());
            return;
        }
        var data = Base64.getEncoder().encodeToString(pngBytes(value));
        item.addProperty("type", "image");
        item.addProperty("mimeType", "image/png");
        item.addProperty("data", data);
    }

    private static byte[] pngBytes(Object value) {
        if (value instanceof byte[] png) return png;
        throw new IllegalStateException("Expected capture PNG");
    }
}
