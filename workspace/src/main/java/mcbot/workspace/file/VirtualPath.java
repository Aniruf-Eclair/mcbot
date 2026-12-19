package mcbot.workspace.file;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.regex.Pattern;
import mcbot.workspace.exception.WorkspaceException;

/** No host path parsing here. Reject traversal before collapsing dots or repeated separators. */
public final class VirtualPath {
    private static final Pattern DEVICE = Pattern.compile(
            "(?i)(con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³])(?:\\..*)?");

    private VirtualPath() {}

    public static String normalize(String path) {
        if (path == null || !path.startsWith("/") || path.startsWith("//")) throw WorkspaceException.invalid();
        return "/" + relative(path.substring(1));
    }

    public static String relative(String path) {
        if (path == null || path.startsWith("/") || path.length() > 4096) throw WorkspaceException.invalid();
        var parts = new ArrayList<String>();
        for (String raw : path.split("/")) {
            if (raw.isEmpty() || raw.equals(".")) continue;
            String part = Normalizer.normalize(raw, Normalizer.Form.NFC);
            if (part.endsWith(".") || part.endsWith(" ") || part.indexOf('\\') >= 0 || part.indexOf(':') >= 0
                    || part.length() > 255 || parts.size() == 64 || DEVICE.matcher(part).matches()
                    || part.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE)) {
                throw WorkspaceException.invalid();
            }
            parts.add(part);
        }
        return String.join("/", parts);
    }
}
