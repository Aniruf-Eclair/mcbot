package mcbot.platform.api.aniruf.interact.constant;

import java.util.Set;

/** The guarded use port accepts only plain, stable full blocks with matching item and block ids. */
public final class PlacementBlocks {
    public static final Set<String> COMMON = Set.of(
            "minecraft:dirt", "minecraft:cobblestone", "minecraft:stone", "minecraft:cobbled_deepslate",
            "minecraft:andesite", "minecraft:granite", "minecraft:diorite", "minecraft:netherrack",
            "minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:birch_planks");

    private PlacementBlocks() {}
}
