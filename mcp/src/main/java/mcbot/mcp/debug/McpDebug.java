package mcbot.mcp.debug;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import mcbot.common.BeanUtil;
import mcbot.mcp.domain.McpClientInfo;
import mcbot.mcp.wire.ModJson;
import mcbot.mcp.domain.McpStatusView;

public final class McpDebug {
    private record EndpointMarker(Integer port, String instance) {}

    private static final String PROJECT_AGENT = "MCBot 项目 agent";
    public enum AgentStatus {
        READY(null), MODEL_UNAVAILABLE("MCBot Agent 暂时无法回复：模型调用失败。"),
        INSUFFICIENT_BALANCE("MCBot Agent 暂时无法回复：模型余额不足。");

        private final String notice;

        AgentStatus(String notice) { this.notice = notice; }
    }

    private static final long AGENT_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(15);
    private static final int FAILURE_NOTICE_LIMIT = 128;
    private final LinkedHashMap<String, McpClientInfo> clients = new LinkedHashMap<>(32, 0.75f, true);
    private final String world;
    private final String epoch;
    private final LongSupplier nanoTime;
    private final String instance = UUID.randomUUID().toString();
    private String agentSession;
    private long agentLastContact;
    private String announcedAgentSession;
    private boolean announcedAgentOnline;
    private AgentStatus agentStatus = AgentStatus.READY;
    private final ArrayDeque<String> pendingFailureNotices = new ArrayDeque<>();
    private final LinkedHashSet<String> notifiedFailedRequests = new LinkedHashSet<>();

    public McpDebug(String world, LongSupplier nanoTime) {
        this(world, world, nanoTime);
    }

    public McpDebug(String world, String epoch, LongSupplier nanoTime) {
        this.world = world;
        this.epoch = epoch;
        this.nanoTime = nanoTime;
    }

    public void publish(Path marker, Integer port) throws IOException {
        Path temp = Files.createTempFile(marker.getParent(), "mcbot-mcp-", ".tmp");
        try {
            Files.writeString(temp, ModJson.stringify(new EndpointMarker(port, instance)));
            Files.move(temp, marker, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }

    public synchronized String initialize(String clientName, String clientVersion) {
        String session = UUID.randomUUID().toString();
        var client = new McpClientInfo();
        client.setName(trim(clientName, "未命名客户端"));
        client.setVersion(trim(clientVersion, ""));
        client.setStarted(System.currentTimeMillis());
        clients.put(session, client);
        seen(session, "initialize", null);
        return session;
    }

    private static String trim(String raw, String fallback) {
        if (raw == null) return fallback;
        return raw.substring(0, Math.min(raw.length(), 100));
    }

    public synchronized void seen(String session, String method, String tool) {
        String key = session == null ? "" : session;
        McpClientInfo client = clients.get(key);
        if (client == null) {
            client = new McpClientInfo();
            client.setName("未标识的 MCP 请求");
            clients.put(key, client);
        }
        if (PROJECT_AGENT.equals(client.getName()) && "initialize".equals(client.getMethod())
                && "notifications/initialized".equals(method)) {
            agentSession = session;
            agentLastContact = nanoTime.getAsLong();
        } else if (session != null && session.equals(agentSession)) {
            if ("DELETE".equals(method)) agentSession = null;
            else if ("changes".equals(tool)) agentLastContact = nanoTime.getAsLong();
        }
        client.setLastSeen(System.currentTimeMillis());
        client.setMethod(method);
        if (tool != null) client.setLastTool(tool);
        client.setEnded(method.equals("DELETE"));
        while (clients.size() > 64) clients.remove(clients.keySet().iterator().next());
    }

    synchronized String agentNotice() {
        String connection = agentConnectionNotice();
        if (connection != null) return connection;
        return pendingFailureNotices.pollFirst();
    }

    public synchronized boolean reportAgentStatus(String session, String epoch, AgentStatus status, String requestMessageId) {
        if (!isAgentSession(session, epoch)) return false;
        if (status != AgentStatus.READY && (requestMessageId == null ? agentStatus == AgentStatus.READY
                : notifiedFailedRequests.add(requestMessageId))) {
            if (notifiedFailedRequests.size() > FAILURE_NOTICE_LIMIT)
                notifiedFailedRequests.remove(notifiedFailedRequests.iterator().next());
            if (pendingFailureNotices.size() == FAILURE_NOTICE_LIMIT) pendingFailureNotices.removeFirst();
            pendingFailureNotices.addLast(status.notice);
        }
        agentStatus = status;
        return true;
    }

    public synchronized boolean isAgentSession(String session, String epoch) {
        return session != null && session.equals(agentSession) && this.epoch.equals(epoch);
    }

    private String agentConnectionNotice() {
        boolean online = agentSession != null && nanoTime.getAsLong() - agentLastContact < AGENT_TIMEOUT_NANOS;
        if (!online) {
            if (!announcedAgentOnline) return null;
            announcedAgentOnline = false;
            return "MCBot Agent 已断开";
        }
        if (announcedAgentOnline && agentSession.equals(announcedAgentSession)) return null;
        String notice = announcedAgentSession == null ? "MCBot Agent 已连接" : "MCBot Agent 已重新连接";
        announcedAgentSession = agentSession;
        announcedAgentOnline = true;
        return notice;
    }

    public synchronized Boolean active(String session) {
        McpClientInfo client = clients.get(session);
        return client != null && !Boolean.TRUE.equals(client.getEnded());
    }

    public synchronized McpStatusView status() {
        List<McpClientInfo> entries = BeanUtil.beanListCopy(List.copyOf(clients.values()), McpClientInfo.class);
        return new McpStatusView(instance, world, entries);
    }
}
