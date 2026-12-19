package mcbot.common.information.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Information categories that can be combined on a method. Order carries no priority. */
@Getter
@RequiredArgsConstructor
public enum MethodTag {
    // Body and capabilities
    SELF("Self", "自身"),
    VITAL("Vital signs", "生理状态"),
    POSTURE("Posture", "姿态"),
    INVENTORY("Inventory", "背包"),
    EQUIPMENT("Equipment", "装备"),
    EFFECT("Status effect", "状态效果"),
    CAPABILITY("Capability", "能力"),

    // Senses and surroundings
    VISION("Vision", "视觉"),
    SOUND("Sound", "声音"),
    CONTACT("Contact", "接触"),
    ENVIRONMENT("Environment", "环境"),
    WEATHER("Weather", "天气"),
    TIME("Time", "时间"),
    TERRAIN("Terrain", "地形"),
    STRUCTURE("Structure", "结构"),
    BLOCK("Block", "方块"),
    ITEM("Item", "物品"),
    ENTITY("Entity", "实体"),
    ENTITY_GROUP("Entity group", "实体集群"),
    PLAYER("Player", "玩家"),

    // Activities
    MOVEMENT("Movement", "移动"),
    NAVIGATION("Navigation", "导航"),
    EXPLORATION("Exploration", "探索"),
    INTERACTION("Interaction", "交互"),
    COLLECTION("Gathering", "收集"),
    CONSTRUCTION("Construction", "建造"),
    DESTRUCTION("Destruction", "破坏"),
    PRODUCTION("Production", "生产"),
    COMBAT("Combat", "战斗"),
    SURVIVAL("Survival", "生存"),
    SOCIAL("Social activity", "社交"),
    COMMUNICATION("Communication", "交流"),

    // Nature of the information
    OBSERVATION("Observation", "观测"),
    INTENTION("Intention", "意图"),
    EXPECTATION("Expectation", "预期"),
    PREDICTION("Prediction", "预测"),
    ASSESSMENT("Assessment", "评估"),
    MEMORY("Memory", "记忆"),
    EXPERIENCE("Experience", "经验"),
    TASK("Task", "任务"),
    PROGRESS("Progress", "进展"),
    OUTCOME("Outcome", "执行结果"),
    EVENT("Event", "事件"),
    STATE("State", "状态");

    private final String englishName;
    private final String chineseName;
}
