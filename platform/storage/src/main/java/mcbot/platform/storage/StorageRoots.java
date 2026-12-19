package mcbot.platform.storage;

/** Instance-level and world-level storage views installed together by the loader. */
public record StorageRoots(InstanceStorage instance, WorldStorage world) {}