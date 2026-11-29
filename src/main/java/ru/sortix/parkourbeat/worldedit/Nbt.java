package ru.sortix.parkourbeat.worldedit;

import lombok.NonNull;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Минимальный NBT для схематик: без зависимостей от ядра и WorldEdit.
 * Компаунд - {@link LinkedHashMap}, список - {@link NbtList}, остальное - обычные
 * Java-типы (Byte, Short, Integer, Long, Float, Double, byte[], String, int[], long[]).
 */
final class Nbt {
    static final byte END = 0, BYTE = 1, SHORT = 2, INT = 3, LONG = 4, FLOAT = 5, DOUBLE = 6,
        BYTE_ARRAY = 7, STRING = 8, LIST = 9, COMPOUND = 10, INT_ARRAY = 11, LONG_ARRAY = 12;

    private Nbt() {
    }

    static final class NbtList {
        byte type;
        final List<Object> items;

        NbtList(byte type, List<Object> items) {
            this.type = type;
            this.items = items;
        }
    }

    /** Корень файла: имя и компаунд. */
    static final class Root {
        final String name;
        final Map<String, Object> tag;

        Root(String name, Map<String, Object> tag) {
            this.name = name;
            this.tag = tag;
        }
    }

    @NonNull
    static Root readRoot(@NonNull DataInput in) throws IOException {
        byte type = in.readByte();
        if (type != COMPOUND) throw new IOException("корень схематики не компаунд");
        String name = in.readUTF();
        return new Root(name, readCompound(in, 0));
    }

    static void writeRoot(@NonNull DataOutput out, @NonNull String name, @NonNull Map<String, Object> tag) throws IOException {
        out.writeByte(COMPOUND);
        out.writeUTF(name);
        writeCompound(out, tag);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> compound(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    static NbtList list(Object value) {
        return value instanceof NbtList ? (NbtList) value : null;
    }

    static int asInt(Object value, int def) {
        return value instanceof Number ? ((Number) value).intValue() : def;
    }

    private static Map<String, Object> readCompound(DataInput in, int depth) throws IOException {
        if (depth > 512) throw new IOException("слишком глубокий NBT");
        Map<String, Object> map = new LinkedHashMap<>();
        while (true) {
            byte type = in.readByte();
            if (type == END) return map;
            String key = in.readUTF();
            map.put(key, readPayload(in, type, depth + 1));
        }
    }

    private static Object readPayload(DataInput in, byte type, int depth) throws IOException {
        switch (type) {
            case BYTE: return in.readByte();
            case SHORT: return in.readShort();
            case INT: return in.readInt();
            case LONG: return in.readLong();
            case FLOAT: return in.readFloat();
            case DOUBLE: return in.readDouble();
            case BYTE_ARRAY: {
                byte[] data = new byte[checkedLength(in.readInt())];
                in.readFully(data);
                return data;
            }
            case STRING: return in.readUTF();
            case LIST: {
                byte itemType = in.readByte();
                int length = checkedLength(in.readInt());
                List<Object> items = new ArrayList<>(Math.min(length, 4096));
                for (int i = 0; i < length; i++) items.add(readPayload(in, itemType, depth + 1));
                return new NbtList(itemType, items);
            }
            case COMPOUND: return readCompound(in, depth);
            case INT_ARRAY: {
                int[] data = new int[checkedLength(in.readInt())];
                for (int i = 0; i < data.length; i++) data[i] = in.readInt();
                return data;
            }
            case LONG_ARRAY: {
                long[] data = new long[checkedLength(in.readInt())];
                for (int i = 0; i < data.length; i++) data[i] = in.readLong();
                return data;
            }
            default: throw new IOException("неизвестный тип NBT " + type);
        }
    }

    private static int checkedLength(int length) throws IOException {
        if (length < 0 || length > 256 * 1024 * 1024) throw new IOException("плохая длина NBT " + length);
        return length;
    }

    static byte typeOf(Object value) {
        if (value instanceof Byte) return BYTE;
        if (value instanceof Short) return SHORT;
        if (value instanceof Integer) return INT;
        if (value instanceof Long) return LONG;
        if (value instanceof Float) return FLOAT;
        if (value instanceof Double) return DOUBLE;
        if (value instanceof byte[]) return BYTE_ARRAY;
        if (value instanceof String) return STRING;
        if (value instanceof NbtList) return LIST;
        if (value instanceof Map) return COMPOUND;
        if (value instanceof int[]) return INT_ARRAY;
        if (value instanceof long[]) return LONG_ARRAY;
        throw new IllegalArgumentException("не NBT: " + (value == null ? "null" : value.getClass()));
    }

    private static void writeCompound(DataOutput out, Map<String, Object> map) throws IOException {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getValue() == null) continue;
            byte type = typeOf(entry.getValue());
            out.writeByte(type);
            out.writeUTF(entry.getKey());
            writePayload(out, type, entry.getValue());
        }
        out.writeByte(END);
    }

    @SuppressWarnings("unchecked")
    private static void writePayload(DataOutput out, byte type, Object value) throws IOException {
        switch (type) {
            case BYTE -> out.writeByte((Byte) value);
            case SHORT -> out.writeShort((Short) value);
            case INT -> out.writeInt((Integer) value);
            case LONG -> out.writeLong((Long) value);
            case FLOAT -> out.writeFloat((Float) value);
            case DOUBLE -> out.writeDouble((Double) value);
            case BYTE_ARRAY -> {
                byte[] data = (byte[]) value;
                out.writeInt(data.length);
                out.write(data);
            }
            case STRING -> out.writeUTF((String) value);
            case LIST -> {
                NbtList list = (NbtList) value;
                byte itemType = list.items.isEmpty() ? (list.type == 0 ? END : list.type) : typeOf(list.items.get(0));
                out.writeByte(itemType);
                out.writeInt(list.items.size());
                for (Object item : list.items) writePayload(out, itemType, item);
            }
            case COMPOUND -> writeCompound(out, (Map<String, Object>) value);
            case INT_ARRAY -> {
                int[] data = (int[]) value;
                out.writeInt(data.length);
                for (int v : data) out.writeInt(v);
            }
            case LONG_ARRAY -> {
                long[] data = (long[]) value;
                out.writeInt(data.length);
                for (long v : data) out.writeLong(v);
            }
            default -> throw new IOException("тип " + type);
        }
    }
}
