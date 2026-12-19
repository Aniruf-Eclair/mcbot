package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Semantic function of a parameter tag within a combination of tags. */
@Getter
@RequiredArgsConstructor
public enum ParamTagKind {
    IDENTITY("Identity", "身份"),
    ATTRIBUTE("Attribute", "属性"),
    QUALIFIER("Qualifier", "属性限定"),
    RELATION("Relation", "关系"),
    CONTEXT("Context", "上下文"),
    STRUCTURE("Structure", "结构"),
    SPATIAL_ROLE("Spatial role", "空间测量角色");

    private final String englishName;
    private final String chineseName;
}
