package mcbot.agent.tool.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Fixed public notices. Neither exception text nor model-supplied tool names belong here. */
@Getter
@RequiredArgsConstructor
public enum PublicToolIssue {
    NO_TOOLS("当前没有可用工具，无法执行这次请求。"),
    UNAVAILABLE("模型请求的工具不可用，无法完成这次请求。"),
    INVALID_ARGUMENTS("工具调用的参数不符合要求，未能完成请求。"),
    UNBOUND("当前没有绑定伙伴，无法获取现场信息。"),
    BINDING_CHANGED("查询期间伙伴绑定已变化，原查询结果已失效。"),
    TIMEOUT("等待工具返回结果超时，暂时无法确认执行结果。"),
    UNKNOWN("未收到有效的工具回执，无法确认执行结果。"),
    INTERRUPTED("操作被中断，无法确认执行结果。"),
    NOT_EXECUTED("这次没有执行操作，请重新说明要做的事。"),
    INCOMPLETE("已停止继续处理，无法确认全部完成。"),
    INVALID_RECEIPT("模型回复与本轮行动回执不符，未发送该回复。"),
    WALK_FAILED("伙伴未能走到目标位置。"),
    COMMAND_FAILED("服务器报告命令执行失败，部分操作可能已生效，无法确认完整结果。"),
    CATALOG_CHANGED("当前世界的工具目录已变化，请重新发起请求。"),
    FAILED("工具执行时发生错误，未能取得有效结果。"),
    REPEATED("模型重复请求相同的操作，已停止重复执行，但没有收到最终答复。"),
    LIMIT("已达到工具查询次数上限，模型仍在请求工具，没有给出最终答复。"),
    NO_ANSWER("工具调用后，模型没有给出有效的结果说明。");

    private final String notice;
}
