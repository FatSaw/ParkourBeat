package ru.sortix.parkourbeat.light;

import io.netty.buffer.ByteBuf;
import lombok.NonNull;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * ПРАВКА СВЕТА В ПАКЕТАХ ДЛЯ КЛИЕНТА 26.x.
 * <p>
 * Сервер 1.16 считает свет как обычно, а перед отправкой игроку в пакетах чанка и
 * обновления света значения внутри областей //setlight сдвигаются на поправку.
 * Мир и сохранённый свет не меняются: убрал область - вернулся обычный свет.
 * <p>
 * Формат (одинаковый с 1.20.2 до 26.3):
 * <ul>
 *     <li>чанк: int x, int z, карты высот, данные секций, блоки-сущности, свет;</li>
 *     <li>обновление света: varint x, varint z, свет;</li>
 *     <li>свет: 4 BitSet (небо, блоки, пустое небо, пустые блоки), список массивов неба,
 *     список массивов блоков (по 2048 байт, по 2 значения в байте).</li>
 * </ul>
 * Секции света начинаются на одну ниже мира; мир сервера 1.16 начинается с Y=0.
 */
public final class LightPatcher {
    private static final int MIN_SECTION = -1;

    private LightPatcher() {
    }

    /**
     * @param chunkPacket true - пакет чанка, false - обновление света
     * @return новый буфер с правкой, или null - править нечего (тогда уходит исходный)
     */
    @Nullable
    public static ByteBuf patch(@NonNull ByteBuf buf, boolean chunkPacket, @NonNull List<LightZone> worldZones) {
        int start = buf.readerIndex();
        ByteBuf in = buf.duplicate();
        readVarInt(in); // id пакета
        int chunkX, chunkZ;
        if (chunkPacket) {
            chunkX = in.readInt();
            chunkZ = in.readInt();
        } else {
            chunkX = readVarInt(in);
            chunkZ = readVarInt(in);
        }
        List<LightZone> zones = null;
        for (LightZone zone : worldZones) {
            if (!zone.touchesChunk(chunkX, chunkZ)) continue;
            if (zones == null) zones = new ArrayList<>();
            zones.add(zone);
        }
        if (zones == null) return null;

        if (chunkPacket) {
            // Карты высот: varint число, у каждой varint тип и long[] (varint длина + long).
            int heightmaps = readVarInt(in);
            for (int i = 0; i < heightmaps; i++) {
                readVarInt(in);
                int longs = readVarInt(in);
                in.skipBytes(longs * 8);
            }
            int dataLength = readVarInt(in);
            in.skipBytes(dataLength);
            int blockEntities = readVarInt(in);
            for (int i = 0; i < blockEntities; i++) {
                in.skipBytes(1 + 2); // xz, y
                readVarInt(in);      // тип
                skipNetworkNbt(in);
            }
        }
        int lightStart = in.readerIndex();

        BitSet skyMask = readBitSet(in);
        BitSet blockMask = readBitSet(in);
        BitSet emptySky = readBitSet(in);
        BitSet emptyBlock = readBitSet(in);
        List<byte[]> sky = readArrays(in);
        List<byte[]> block = readArrays(in);
        ByteBuf tail = in.readRetainedSlice(in.readableBytes());
        try {
            // Небо правим, только если оно у измерения вообще есть (в аду и крае его нет).
            boolean hasSky = !skyMask.isEmpty() || !emptySky.isEmpty();
            boolean changed = false;
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            for (LightZone zone : zones) {
                minY = Math.min(minY, zone.minY);
                maxY = Math.max(maxY, zone.maxY);
            }
            int fromSection = Math.max(0, (minY >> 4) - MIN_SECTION);
            int toSection = Math.min(17, (maxY >> 4) - MIN_SECTION);
            byte[] offsets = new byte[4096];
            for (int index = fromSection; index <= toSection; index++) {
                int sectionY = (index + MIN_SECTION) << 4;
                if (!fillOffsets(offsets, zones, chunkX << 4, sectionY, chunkZ << 4)) continue;
                if (hasSky) changed |= apply(index, skyMask, emptySky, sky, offsets, chunkPacket, true);
                changed |= apply(index, blockMask, emptyBlock, block, offsets, chunkPacket, false);
            }
            if (!changed) return null;

            ByteBuf out = buf.alloc().buffer(buf.readableBytes() + 4096);
            out.writeBytes(buf, start, lightStart - start);
            writeBitSet(out, skyMask);
            writeBitSet(out, blockMask);
            writeBitSet(out, emptySky);
            writeBitSet(out, emptyBlock);
            writeArrays(out, sky);
            writeArrays(out, block);
            out.writeBytes(tail);
            return out;
        } finally {
            tail.release();
        }
    }

    /**
     * Поправка для каждого блока секции (последняя область перекрывает раньшие).
     * @return есть ли в секции хоть одна поправка
     */
    private static boolean fillOffsets(byte[] offsets, List<LightZone> zones, int baseX, int baseY, int baseZ) {
        java.util.Arrays.fill(offsets, Byte.MIN_VALUE);
        boolean any = false;
        for (LightZone zone : zones) {
            int x0 = Math.max(zone.minX, baseX) - baseX, x1 = Math.min(zone.maxX, baseX + 15) - baseX;
            int y0 = Math.max(zone.minY, baseY) - baseY, y1 = Math.min(zone.maxY, baseY + 15) - baseY;
            int z0 = Math.max(zone.minZ, baseZ) - baseZ, z1 = Math.min(zone.maxZ, baseZ + 15) - baseZ;
            if (x0 > x1 || y0 > y1 || z0 > z1) continue;
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    int row = (y << 8) | (z << 4);
                    for (int x = x0; x <= x1; x++) offsets[row | x] = (byte) zone.offset;
                }
            }
            any = true;
        }
        return any;
    }

    /**
     * Правка одной секции одного слоя.
     * <p>
     * Секции без массива в пакете чанка клиент считает так: у неба - полностью светлые
     * (свет приходит сверху), у блоков - тёмные. Поэтому затемнить небо или осветлить
     * блоки там можно только новым массивом с этим же исходным значением.
     */
    private static boolean apply(int index, BitSet mask, BitSet empty, List<byte[]> arrays, byte[] offsets,
                                 boolean chunkPacket, boolean skyLayer) {
        byte[] data;
        if (mask.get(index)) {
            data = arrays.get(position(mask, index));
        } else {
            int base;
            if (empty.get(index)) base = 0;
            else if (chunkPacket) base = skyLayer ? 15 : 0;
            else return false; // в обновлении света эта секция не меняется - исходного значения нет
            boolean matters = false;
            for (byte offset : offsets) {
                if (offset == Byte.MIN_VALUE || offset == 0) continue;
                if ((offset > 0 && base < 15) || (offset < 0 && base > 0)) {
                    matters = true;
                    break;
                }
            }
            if (!matters) return false;
            data = new byte[2048];
            if (base != 0) java.util.Arrays.fill(data, (byte) ((base << 4) | base));
            empty.clear(index);
            mask.set(index);
            arrays.add(position(mask, index), data);
        }
        boolean changed = false;
        for (int i = 0; i < 4096; i++) {
            int offset = offsets[i];
            if (offset == Byte.MIN_VALUE || offset == 0) continue;
            int b = i >> 1;
            int shift = (i & 1) << 2;
            int value = (data[b] >> shift) & 0xF;
            int next = Math.max(0, Math.min(15, value + offset));
            if (next == value) continue;
            data[b] = (byte) ((data[b] & ~(0xF << shift)) | (next << shift));
            changed = true;
        }
        return changed;
    }

    private static int position(BitSet mask, int index) {
        int n = 0;
        for (int i = mask.nextSetBit(0); i >= 0 && i < index; i = mask.nextSetBit(i + 1)) n++;
        return n;
    }

    // ------------------------------------------------------------------ формат

    private static BitSet readBitSet(ByteBuf in) {
        int longs = readVarInt(in);
        long[] words = new long[longs];
        for (int i = 0; i < longs; i++) words[i] = in.readLong();
        return BitSet.valueOf(words);
    }

    private static void writeBitSet(ByteBuf out, BitSet set) {
        long[] words = set.toLongArray();
        writeVarInt(out, words.length);
        for (long word : words) out.writeLong(word);
    }

    private static List<byte[]> readArrays(ByteBuf in) {
        int count = readVarInt(in);
        List<byte[]> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            byte[] data = new byte[readVarInt(in)];
            in.readBytes(data);
            list.add(data);
        }
        return list;
    }

    private static void writeArrays(ByteBuf out, List<byte[]> arrays) {
        writeVarInt(out, arrays.size());
        for (byte[] data : arrays) {
            writeVarInt(out, data.length);
            out.writeBytes(data);
        }
    }

    /** NBT в сети: тип корня без имени; 0 - пусто. */
    private static void skipNetworkNbt(ByteBuf in) {
        byte type = in.readByte();
        if (type == 0) return;
        skipPayload(in, type, 0);
    }

    private static void skipPayload(ByteBuf in, byte type, int depth) {
        if (depth > 512) throw new IllegalStateException("слишком глубокий NBT");
        switch (type) {
            case 1 -> in.skipBytes(1);
            case 2 -> in.skipBytes(2);
            case 3, 5 -> in.skipBytes(4);
            case 4, 6 -> in.skipBytes(8);
            case 7 -> in.skipBytes(in.readInt());
            case 8 -> in.skipBytes(in.readUnsignedShort());
            case 9 -> {
                byte item = in.readByte();
                int length = in.readInt();
                for (int i = 0; i < length; i++) skipPayload(in, item, depth + 1);
            }
            case 10 -> {
                while (true) {
                    byte child = in.readByte();
                    if (child == 0) return;
                    in.skipBytes(in.readUnsignedShort());
                    skipPayload(in, child, depth + 1);
                }
            }
            case 11 -> in.skipBytes(in.readInt() * 4);
            case 12 -> in.skipBytes(in.readInt() * 8);
            default -> throw new IllegalStateException("тип NBT " + type);
        }
    }

    private static int readVarInt(ByteBuf in) {
        int value = 0;
        for (int i = 0; i < 5; i++) {
            byte b = in.readByte();
            value |= (b & 0x7F) << (7 * i);
            if ((b & 0x80) == 0) return value;
        }
        throw new IllegalStateException("varint слишком длинный");
    }

    private static void writeVarInt(ByteBuf out, int value) {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }
}
