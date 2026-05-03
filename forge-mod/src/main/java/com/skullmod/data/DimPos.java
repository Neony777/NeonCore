package com.skullmod.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.Objects;

/**
 * Immutable (dimension, blockPos) key for keying server-wide block-bound data.
 */
public final class DimPos {
    private final ResourceLocation dimension;
    private final BlockPos pos;

    public DimPos(ResourceLocation dimension, BlockPos pos) {
        this.dimension = dimension;
        this.pos = pos.immutable();
    }

    public DimPos(ResourceKey<Level> dimensionKey, BlockPos pos) {
        this(dimensionKey.location(), pos);
    }

    public ResourceLocation dimension() { return dimension; }
    public BlockPos pos() { return pos; }

    public CompoundTag toNbt() {
        CompoundTag t = new CompoundTag();
        t.putString("dim", dimension.toString());
        t.putInt("x", pos.getX());
        t.putInt("y", pos.getY());
        t.putInt("z", pos.getZ());
        return t;
    }

    public static DimPos fromNbt(CompoundTag t) {
        ResourceLocation rl = ResourceLocation.parse(t.getString("dim"));
        return new DimPos(rl, new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z")));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DimPos d)) return false;
        return Objects.equals(dimension, d.dimension) && pos.equals(d.pos);
    }

    @Override
    public int hashCode() {
        return Objects.hash(dimension, pos);
    }

    @Override
    public String toString() {
        return dimension + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}
