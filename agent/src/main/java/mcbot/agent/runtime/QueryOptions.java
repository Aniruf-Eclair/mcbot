package mcbot.agent.runtime;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import lombok.Builder;
import lombok.Data;
import lombok.ToString;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.provider.domain.TokenUsage;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.port.QueryLocalTools;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.common.config.ConfigSnapshot;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.domain.ToolDefinition;

@Data
@Builder
public class QueryOptions {
  private final AgentCatalogDocument catalog;
  private final QueryModelClient modelClient;
  private final QueryToolExecutor toolExecutor;
  private final TranscriptStore transcript;
  private final String userText;
  @ToString.Exclude private final transient UUID playerUuid;
  @ToString.Exclude private final transient TranscriptEntry prewrittenUser;
  @ToString.Exclude private final transient PublicChatSelfResult self;
  private final String rolePromptOverride;
  private final boolean publicChat;
  @ToString.Exclude private final transient QueryTrigger environmentTrigger;
  private final PublicChatSession publicSession;
  private final transient PublicChatLuaDelivery luaDelivery;
  private final transient Consumer<String> publicProgress;
  private final transient Consumer<TokenUsage> publicUsage;
  @Builder.Default private final ConfigSnapshot chatConfig = ChatConfig.DEFAULTS;
  @Builder.Default private final int maxTurns = QueryLimits.DEFAULT_MAX_TURNS;
  private final BooleanSupplier aborted;
  @Builder.Default private final boolean emitMaxTurnReply = true;
  private final ToolCatalogSnapshot toolCatalogSnapshot;
  private final List<ToolDefinition> modelTools;
  /** When set, overrides message-derived policy for public-chat tool visibility. */
  private final ToolPolicyParam toolPolicy;
  private final transient QueryLocalTools localTools;
}
