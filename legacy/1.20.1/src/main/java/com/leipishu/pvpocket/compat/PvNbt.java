package com.leipishu.pvpocket.compat;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;

/**
 * NBT and entity serialisation, which 1.21.11 changed in two ways at once.
 *
 * <p>Getters on {@code CompoundTag} return {@code Optional} from 1.21.11 on, and entity
 * save/load takes a {@code ValueOutput} / {@code ValueInput} view instead of a tag. Both are
 * mechanical, so they live here rather than as conditionals at every call site.
 *
 * <p>The getters return the empty value when the key is absent, which is what the callers relied on
 * before.
 */
public final class PvNbt {

    private PvNbt() {
    }

    /** Reads an int, or 0 when the key is absent or holds another type. */
    public static int getInt(CompoundTag tag, String key) {
        return tag.getInt(key);
    }

    /** Reads a float, or 0 when the key is absent. */
    public static float getFloat(CompoundTag tag, String key) {
        return tag.getFloat(key);
    }

    /** Reads a double, or 0 when the key is absent. */
    public static double getDouble(CompoundTag tag, String key) {
        return tag.getDouble(key);
    }

    /** Reads a string, or "" when the key is absent. */
    public static String getString(CompoundTag tag, String key) {
        return tag.getString(key);
    }

    /** Reads a string, or null when the key is absent. */
    public static String getStringOrNull(CompoundTag tag, String key) {
        return tag.contains(key) ? tag.getString(key) : null;
    }

    /** Reads a nested compound, or an empty one when the key is absent. */
    public static CompoundTag getCompound(CompoundTag tag, String key) {
        return tag.getCompound(key);
    }

    /** Reads a nested list, or an empty one when the key is absent. */
    public static ListTag getList(CompoundTag tag, String key) {
        return tag.getList(key, 10);
    }

    /** Reads the compound at an index of a list, or an empty one when the index is out of range. */
    public static CompoundTag getCompound(ListTag list, int index) {
        return list.getCompound(index);
    }

    /** Serialises an entity, without the id, into a fresh tag. */
    public static CompoundTag save(Entity entity) {
        CompoundTag tag = new CompoundTag();
        entity.saveWithoutId(tag);
        return tag;
    }

    /** Loads an entity from a tag. */
    public static void load(Entity entity, CompoundTag tag, HolderLookup.Provider registries) {
        entity.load(tag);
    }
}
