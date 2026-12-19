package mcbot.common.information;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import mcbot.common.information.domain.InfoLabel;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

public final class InfoLabels {
    private static final String METHOD = "method";
    private static final String PARAM = "param";
    private static final Pattern ID_COMPONENT = Pattern.compile("[a-z][a-z0-9_.-]{0,63}");

    private InfoLabels() {}

    public static InfoLabel method(MethodTag tag) {
        return new InfoLabel(id(METHOD, tag), tag.getEnglishName(), tag.getChineseName());
    }

    public static InfoLabel param(ParamTag tag) {
        return new InfoLabel(id(PARAM, tag), tag.getEnglishName(), tag.getChineseName());
    }

    public static List<InfoLabel> standard() {
        return Stream.concat(Arrays.stream(MethodTag.values()).map(InfoLabels::method),
                Arrays.stream(ParamTag.values()).map(InfoLabels::param)).toList();
    }

    public static boolean isExtensionNamespace(String value) {
        return isIdComponent(value) && !METHOD.equals(value) && !PARAM.equals(value);
    }

    public static boolean isIdComponent(String value) {
        return value != null && ID_COMPONENT.matcher(value).matches();
    }

    private static String id(String namespace, Enum<?> tag) {
        return namespace + ":" + tag.name().toLowerCase(Locale.ROOT);
    }
}
