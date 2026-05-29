package com.mixan.aicompanion.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-world persistent storage for the companion's name. */
public class CompanionSavedData extends SavedData {

    private static final String ID = "aicompanion_data";

    private String companionName = "";
    private boolean decided = false;

    public static CompanionSavedData get(MinecraftServer server) {
        ServerLevel level = server.overworld();
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(CompanionSavedData::new, CompanionSavedData::load), ID);
    }

    private static CompanionSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionSavedData data = new CompanionSavedData();
        data.companionName = tag.getString("companionName");
        data.decided = tag.getBoolean("decided");
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString("companionName", this.companionName);
        tag.putBoolean("decided", this.decided);
        return tag;
    }

    public String getCompanionName() {
        return this.companionName;
    }

    public void setCompanionName(String name) {
        this.companionName = name;
        this.setDirty();
    }

    public boolean isDecided() {
        return this.decided;
    }

    public void setDecided(boolean decided) {
        this.decided = decided;
        this.setDirty();
    }
}
