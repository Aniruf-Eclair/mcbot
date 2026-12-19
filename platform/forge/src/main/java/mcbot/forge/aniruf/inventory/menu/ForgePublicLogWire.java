package mcbot.forge.aniruf.inventory.menu;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.forge.exception.ForgeException;

/** Add one optional page to the existing public opening view. Applies and receipts carry that page alone. */
public final class ForgePublicLogWire {
    private static final Gson JSON = new Gson();
    private static final String PAGE = "publicLogs";

    private ForgePublicLogWire() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    static byte[] open(byte[] agentView, PublicLogView logs) {
        return encode(object(agentView), logs);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static byte[] page(PublicLogView logs) {
        return encode(new JsonObject(), logs);
    }

    private static byte[] encode(JsonObject root, PublicLogView logs) {
        root.add(PAGE, JSON.toJsonTree(logs));
        return JSON.toJson(root).getBytes(UTF_8);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    public static PublicLogView readView(byte[] data) {
        return JSON.fromJson(object(data).get(PAGE), PublicLogView.class);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    static PublicLogView readChanges(byte[] data) {
        var root = object(data);
        if (!root.has(PAGE)) return null;
        var logs = JSON.fromJson(root.get(PAGE), PublicLogView.class);
        // As with the other pages, reject omitted, extra, duplicate, mixed or coerced fields.
        if (logs == null || !Arrays.equals(data, page(logs))) {
            throw ForgeException.invalidArgument("公屏日志配置无效。");
        }
        return logs;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private static JsonObject object(byte[] data) {
        return JsonParser.parseString(new String(data, UTF_8)).getAsJsonObject();
    }
}
