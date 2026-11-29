package ru.sortix.parkourbeat.light;

import lombok.NonNull;

import javax.annotation.Nullable;

/**
 * Область с поправкой света (команда //setlight): от -15 (полная темнота) до +15.
 * Поправка прибавляется к свету неба и к свету блоков, итог от 0 до 15.
 */
public final class LightZone {
    public final int minX, minY, minZ, maxX, maxY, maxZ;
    public final int offset;

    public LightZone(int x1, int y1, int z1, int x2, int y2, int z2, int offset) {
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
        this.offset = Math.max(-15, Math.min(15, offset));
    }

    public boolean touchesChunk(int chunkX, int chunkZ) {
        int x = chunkX << 4, z = chunkZ << 4;
        return this.maxX >= x && this.minX <= x + 15 && this.maxZ >= z && this.minZ <= z + 15;
    }

    /** Новая область целиком закрывает эту: старая больше ни на что не влияет. */
    public boolean coveredBy(@NonNull LightZone other) {
        return other.minX <= this.minX && other.minY <= this.minY && other.minZ <= this.minZ
            && other.maxX >= this.maxX && other.maxY >= this.maxY && other.maxZ >= this.maxZ;
    }

    @NonNull
    public String serialize() {
        return this.minX + " " + this.minY + " " + this.minZ + " " + this.maxX + " " + this.maxY + " " + this.maxZ + " " + this.offset;
    }

    @Nullable
    public static LightZone deserialize(@NonNull String value) {
        try {
            String[] p = value.trim().split("\\s+");
            if (p.length != 7) return null;
            return new LightZone(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]), Integer.parseInt(p[6]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
