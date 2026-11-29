package ru.sortix.parkourbeat.worldedit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import lombok.NonNull;

import javax.annotation.Nullable;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * СХЕМАТИКИ ИЗ НОВЫХ ВЕРСИЙ (Sponge v3) ДЛЯ FAWE НА 1.16.5.
 * <p>
 * WorldEdit 7.3+ (1.20.5 и новее, в том числе 26.x) пишет схематики в формате v3:
 * всё лежит внутри тега Schematic, блоки в Blocks{Palette, Data, BlockEntities}.
 * FAWE под 1.16.5 знает только v2 и пишет «Version: -1, DataVersion: -1».
 * <p>
 * Здесь файл переписывается в v2:
 * <ul>
 *     <li>блоки сверяются с реестром FAWE (новые блоки туда кладёт PB Blocks);
 *     переименованные с 1.16 возвращаются к старым именам, лишние свойства
 *     (которых нет у блока на сервере) убираются, совсем неизвестные - воздух;</li>
 *     <li>DataVersion ставится серверная: палитра уже под сервер, и FAWE не будет
 *     пытаться «обновлять» её из будущей версии;</li>
 *     <li>таблички, сундуки, головы и флаги переводятся в формат 1.16,
 *     у остальных блоков-сущностей остаются только их тип и место;</li>
 *     <li>сущности (рамки, стойки) и биомы не переносятся: их формат 26.x
 *     старый FAWE не прочитает.</li>
 * </ul>
 */
public final class SchematicUpgrade {
    /** Версия 1.21.5: с неё текст в NBT хранится тегами, а не строкой JSON. */
    private static final int TEXT_AS_NBT_SINCE = 4325;

    private static final Map<String, String> RENAMED = Map.of(
        "minecraft:short_grass", "minecraft:grass",
        "minecraft:dirt_path", "minecraft:grass_path",
        "minecraft:iron_chain", "minecraft:chain");

    private SchematicUpgrade() {
    }

    public static final class Result {
        public int states;
        public int unknown;
        public int trimmed;
        public int droppedEntities;
        public final List<String> unknownNames = new ArrayList<>();
    }

    /** Схематика в формате v3 (или вообще не схематика) - по первым байтам файла. */
    public static boolean isV3(@NonNull File file) {
        try {
            Nbt.Root root = read(file);
            return schematicTag(root) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Что внутри файла (для лога, когда перевод не понадобился или не вышел). */
    @NonNull
    public static String describe(@NonNull File file) {
        try {
            Nbt.Root root = read(file);
            Map<String, Object> inner = Nbt.compound(root.tag.get("Schematic"));
            Map<String, Object> tag = inner != null ? inner : root.tag;
            return "корень '" + root.name + "'" + (inner != null ? " > Schematic" : "") + ", Version=" + tag.get("Version")
                + ", DataVersion=" + tag.get("DataVersion") + ", ключи " + tag.keySet();
        } catch (Throwable t) {
            return "не читается как NBT: " + t;
        }
    }

    @Nullable
    private static Map<String, Object> schematicTag(@NonNull Nbt.Root root) {
        Map<String, Object> inner = Nbt.compound(root.tag.get("Schematic"));
        if (inner != null && Nbt.asInt(inner.get("Version"), 0) >= 3) return inner;
        if (Nbt.asInt(root.tag.get("Version"), 0) >= 3) return root.tag;
        return null;
    }

    @NonNull
    private static Nbt.Root read(@NonNull File file) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file.toPath()))) {
            raw.mark(2);
            int b1 = raw.read(), b2 = raw.read();
            raw.reset();
            InputStream in = b1 == 0x1f && b2 == 0x8b ? new GZIPInputStream(raw, 65536) : raw;
            return Nbt.readRoot(new DataInputStream(new BufferedInputStream(in, 65536)));
        }
    }

    /**
     * Переписать файл в v2 на месте (оригинал копируется в backup).
     *
     * @param known   есть ли такое состояние блока на сервере (строка вида minecraft:x[a=b])
     * @param exists  есть ли такой блок вообще (без свойств)
     * @return null, если файл не v3 и трогать его не надо
     */
    @Nullable
    public static Result upgrade(@NonNull File file, @NonNull File backup, int serverDataVersion,
                                 @NonNull Predicate<String> known, @NonNull Predicate<String> exists) throws IOException {
        Nbt.Root root = read(file);
        Map<String, Object> v3 = schematicTag(root);
        if (v3 == null) return null;
        int dataVersion = Nbt.asInt(v3.get("DataVersion"), 0);
        Result result = new Result();

        int width = Nbt.asInt(v3.get("Width"), 0) & 0xFFFF;
        int height = Nbt.asInt(v3.get("Height"), 0) & 0xFFFF;
        int length = Nbt.asInt(v3.get("Length"), 0) & 0xFFFF;
        int[] offset = v3.get("Offset") instanceof int[] o && o.length == 3 ? o : new int[3];
        int[] origin = new int[3];
        Map<String, Object> meta = Nbt.compound(v3.get("Metadata"));
        Map<String, Object> weMeta = meta == null ? null : Nbt.compound(meta.get("WorldEdit"));
        if (weMeta != null && weMeta.get("Origin") instanceof int[] o && o.length == 3) origin = o;

        Map<String, Object> blocks = Nbt.compound(v3.get("Blocks"));
        Map<String, Object> palette = blocks == null ? null : Nbt.compound(blocks.get("Palette"));
        byte[] data = blocks == null ? null : (blocks.get("Data") instanceof byte[] d ? d : null);
        if (palette == null || data == null) throw new IOException("в схематике нет блоков");

        // Палитра: старый номер -> новый (разные состояния 26.2 могут стать одним).
        Map<String, Integer> newPalette = new LinkedHashMap<>();
        Map<Integer, Integer> remap = new HashMap<>();
        Map<String, String> cache = new HashMap<>();
        for (Map.Entry<String, Object> entry : palette.entrySet()) {
            String fixed = cache.computeIfAbsent(entry.getKey(), state -> fixState(state, known, exists, result));
            Integer id = newPalette.get(fixed);
            if (id == null) {
                id = newPalette.size();
                newPalette.put(fixed, id);
            }
            remap.put(Nbt.asInt(entry.getValue(), 0), id);
        }
        result.states = palette.size();

        ByteArrayOutputStream blockData = new ByteArrayOutputStream(data.length);
        int pos = 0;
        while (pos < data.length) {
            int value = 0, shift = 0;
            byte b;
            do {
                if (pos >= data.length) throw new IOException("обрезанные данные блоков");
                b = data[pos++];
                value |= (b & 0x7F) << shift;
                shift += 7;
                if (shift > 35) throw new IOException("плохие данные блоков");
            } while ((b & 0x80) != 0);
            Integer mapped = remap.get(value);
            writeVarInt(blockData, mapped == null ? 0 : mapped);
        }

        Map<String, Object> v2 = new LinkedHashMap<>();
        v2.put("Version", 2);
        v2.put("DataVersion", serverDataVersion);
        v2.put("Width", (short) width);
        v2.put("Height", (short) height);
        v2.put("Length", (short) length);
        v2.put("Offset", new int[]{origin[0] + offset[0], origin[1] + offset[1], origin[2] + offset[2]});
        Map<String, Object> v2meta = new LinkedHashMap<>();
        v2meta.put("WEOffsetX", offset[0]);
        v2meta.put("WEOffsetY", offset[1]);
        v2meta.put("WEOffsetZ", offset[2]);
        if (meta != null && meta.get("Name") instanceof String name) v2meta.put("Name", name);
        if (meta != null && meta.get("Author") instanceof String author) v2meta.put("Author", author);
        v2.put("Metadata", v2meta);
        v2.put("PaletteMax", newPalette.size());
        Map<String, Object> paletteTag = new LinkedHashMap<>();
        newPalette.forEach(paletteTag::put);
        v2.put("Palette", paletteTag);
        v2.put("BlockData", blockData.toByteArray());

        Nbt.NbtList oldTiles = Nbt.list(blocks.get("BlockEntities"));
        List<Object> tiles = new ArrayList<>();
        if (oldTiles != null) {
            for (Object item : oldTiles.items) {
                Map<String, Object> tile = Nbt.compound(item);
                if (tile == null) continue;
                Map<String, Object> converted = convertTile(tile, dataVersion);
                if (converted != null) tiles.add(converted);
            }
        }
        v2.put("BlockEntities", new Nbt.NbtList(Nbt.COMPOUND, tiles));
        Nbt.NbtList entities = Nbt.list(v3.get("Entities"));
        result.droppedEntities = entities == null ? 0 : entities.items.size();

        // Сначала во временный файл, потом подмена: оборванная запись не испортит схематику.
        File parent = backup.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("нет папки " + parent);
        Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        File temp = new File(file.getParentFile(), file.getName() + ".pbtmp");
        try (OutputStream out = new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp.toPath()), 65536))) {
            Nbt.writeRoot(new DataOutputStream(out), "Schematic", v2);
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return result;
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        while ((value & ~0x7F) != 0) {
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    // ------------------------------------------------------------------ блоки

    @NonNull
    static String fixState(@NonNull String state, @NonNull Predicate<String> known,
                           @NonNull Predicate<String> exists, @NonNull Result result) {
        String name = state;
        String props = "";
        int open = state.indexOf('[');
        if (open >= 0 && state.endsWith("]")) {
            name = state.substring(0, open);
            props = state.substring(open + 1, state.length() - 1);
        }
        name = name.toLowerCase(Locale.ROOT);
        if (!name.contains(":")) name = "minecraft:" + name;
        String renamed = RENAMED.get(name);
        if (renamed != null && !exists.test(name)) name = renamed;

        String full = props.isEmpty() ? name : name + "[" + props + "]";
        if (known.test(full)) return full;
        if (!exists.test(name)) {
            result.unknown++;
            if (result.unknownNames.size() < 8 && !result.unknownNames.contains(name)) result.unknownNames.add(name);
            return "minecraft:air";
        }
        // Блок есть, но какое-то свойство нет (например waterlogged у листвы появилось позже):
        // оставляем только те свойства, которые сервер принимает.
        List<String> kept = new ArrayList<>();
        for (String prop : props.split(",")) {
            if (prop.isBlank()) continue;
            if (known.test(name + "[" + prop.trim() + "]")) kept.add(prop.trim());
        }
        String trimmed = kept.isEmpty() ? name : name + "[" + String.join(",", kept) + "]";
        result.trimmed++;
        return known.test(trimmed) ? trimmed : name;
    }

    // ------------------------------------------------------------------ блоки-сущности

    @Nullable
    private static Map<String, Object> convertTile(@NonNull Map<String, Object> tile, int dataVersion) {
        if (!(tile.get("Pos") instanceof int[] pos) || pos.length != 3) return null;
        String id = tile.get("Id") instanceof String s ? s.toLowerCase(Locale.ROOT) : null;
        if (id == null) return null;
        if (!id.contains(":")) id = "minecraft:" + id;
        Map<String, Object> data = Nbt.compound(tile.get("Data"));
        if (data == null) data = new LinkedHashMap<>();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("Pos", pos);
        switch (id) {
            case "minecraft:sign", "minecraft:hanging_sign" -> {
                // Новые таблички (и подвесные) у PB Blocks живут на обычной сущности таблички.
                out.put("Id", "minecraft:sign");
                Map<String, Object> front = Nbt.compound(data.get("front_text"));
                Nbt.NbtList messages = front == null ? null : Nbt.list(front.get("messages"));
                for (int i = 0; i < 4; i++) {
                    Object line = messages != null && i < messages.items.size() ? messages.items.get(i) : "";
                    out.put("Text" + (i + 1), textJson(line, dataVersion));
                }
                Object color = front == null ? null : front.get("color");
                out.put("Color", color instanceof String c ? c : "black");
                // Старые схематики (до 1.20) уже с Text1..4: переносим как есть.
                for (int i = 1; i <= 4; i++) {
                    if (front == null && data.get("Text" + i) instanceof String old) out.put("Text" + i, old);
                }
            }
            case "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:shulker_box",
                 "minecraft:dispenser", "minecraft:dropper", "minecraft:hopper", "minecraft:furnace",
                 "minecraft:blast_furnace", "minecraft:smoker", "minecraft:brewing_stand" -> {
                out.put("Id", id);
                Nbt.NbtList items = Nbt.list(data.get("Items"));
                if (items != null) out.put("Items", new Nbt.NbtList(Nbt.COMPOUND, convertItems(items)));
                if (data.get("CustomName") != null) out.put("CustomName", textJson(data.get("CustomName"), dataVersion));
            }
            case "minecraft:skull" -> {
                out.put("Id", id);
                Map<String, Object> owner = skullOwner(data);
                if (owner != null) out.put("SkullOwner", owner);
            }
            case "minecraft:banner" -> {
                out.put("Id", id);
                Nbt.NbtList patterns = Nbt.list(data.get("patterns"));
                if (patterns != null) out.put("Patterns", new Nbt.NbtList(Nbt.COMPOUND, convertPatterns(patterns)));
                else if (Nbt.list(data.get("Patterns")) != null) out.put("Patterns", data.get("Patterns"));
            }
            default -> out.put("Id", id);
        }
        return out;
    }

    @NonNull
    private static List<Object> convertItems(@NonNull Nbt.NbtList items) {
        List<Object> out = new ArrayList<>();
        for (Object raw : items.items) {
            Map<String, Object> item = Nbt.compound(raw);
            if (item == null || !(item.get("id") instanceof String id)) continue;
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("Slot", (byte) Nbt.asInt(item.get("Slot"), 0));
            copy.put("id", id);
            int count = Nbt.asInt(item.get("count"), Nbt.asInt(item.get("Count"), 1));
            copy.put("Count", (byte) Math.max(1, Math.min(127, count)));
            out.add(copy);
        }
        return out;
    }

    @Nullable
    private static Map<String, Object> skullOwner(@NonNull Map<String, Object> data) {
        Map<String, Object> old = Nbt.compound(data.get("SkullOwner"));
        if (old != null) return old;
        Object rawProfile = data.get("profile");
        Map<String, Object> owner = new LinkedHashMap<>();
        if (rawProfile instanceof String name) {
            owner.put("Name", name);
            return owner;
        }
        Map<String, Object> profile = Nbt.compound(rawProfile);
        if (profile == null) return null;
        if (profile.get("id") instanceof int[] uuid && uuid.length == 4) owner.put("Id", uuid);
        if (profile.get("name") instanceof String name) owner.put("Name", name);
        Nbt.NbtList props = Nbt.list(profile.get("properties"));
        if (props != null) {
            List<Object> textures = new ArrayList<>();
            for (Object raw : props.items) {
                Map<String, Object> prop = Nbt.compound(raw);
                if (prop == null || !"textures".equals(prop.get("name")) || !(prop.get("value") instanceof String value)) continue;
                Map<String, Object> texture = new LinkedHashMap<>();
                texture.put("Value", value);
                if (prop.get("signature") instanceof String signature) texture.put("Signature", signature);
                textures.add(texture);
            }
            if (!textures.isEmpty()) {
                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put("textures", new Nbt.NbtList(Nbt.COMPOUND, textures));
                owner.put("Properties", properties);
                // У головы с текстурой без Id клиент 1.16 её не покажет.
                owner.putIfAbsent("Id", uuidFor(textures));
            }
        }
        return owner.isEmpty() ? null : owner;
    }

    /** Постоянный UUID от текстуры: одинаковые головы остаются одинаковыми. */
    private static int[] uuidFor(List<Object> textures) {
        Map<String, Object> first = Nbt.compound(textures.get(0));
        java.util.UUID id = java.util.UUID.nameUUIDFromBytes(String.valueOf(first == null ? "" : first.get("Value"))
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long most = id.getMostSignificantBits(), least = id.getLeastSignificantBits();
        return new int[]{(int) (most >> 32), (int) most, (int) (least >> 32), (int) least};
    }

    private static final Map<String, String> PATTERNS = Map.ofEntries(
        Map.entry("base", "b"), Map.entry("square_bottom_left", "bl"), Map.entry("square_bottom_right", "br"),
        Map.entry("square_top_left", "tl"), Map.entry("square_top_right", "tr"), Map.entry("stripe_bottom", "bs"),
        Map.entry("stripe_top", "ts"), Map.entry("stripe_left", "ls"), Map.entry("stripe_right", "rs"),
        Map.entry("stripe_center", "cs"), Map.entry("stripe_middle", "ms"), Map.entry("stripe_downright", "drs"),
        Map.entry("stripe_downleft", "dls"), Map.entry("small_stripes", "ss"), Map.entry("cross", "cr"),
        Map.entry("straight_cross", "sc"), Map.entry("triangle_bottom", "bt"), Map.entry("triangle_top", "tt"),
        Map.entry("triangles_bottom", "bts"), Map.entry("triangles_top", "tts"), Map.entry("diagonal_left", "ld"),
        Map.entry("diagonal_up_right", "rd"), Map.entry("diagonal_up_left", "lud"), Map.entry("diagonal_right", "rud"),
        Map.entry("circle", "mc"), Map.entry("rhombus", "mr"), Map.entry("half_vertical", "vh"),
        Map.entry("half_horizontal", "hh"), Map.entry("half_vertical_right", "vhr"),
        Map.entry("half_horizontal_bottom", "hhb"), Map.entry("border", "bo"), Map.entry("curly_border", "cbo"),
        Map.entry("gradient", "gra"), Map.entry("gradient_up", "gru"), Map.entry("bricks", "bri"),
        Map.entry("globe", "glb"), Map.entry("creeper", "cre"), Map.entry("skull", "sku"),
        Map.entry("flower", "flo"), Map.entry("mojang", "moj"), Map.entry("piglin", "pig"));
    private static final List<String> COLORS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime",
        "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    @NonNull
    private static List<Object> convertPatterns(@NonNull Nbt.NbtList patterns) {
        List<Object> out = new ArrayList<>();
        for (Object raw : patterns.items) {
            Map<String, Object> pattern = Nbt.compound(raw);
            if (pattern == null || !(pattern.get("pattern") instanceof String id)) continue;
            String code = PATTERNS.get(id.replace("minecraft:", ""));
            int color = pattern.get("color") instanceof String c ? COLORS.indexOf(c) : -1;
            if (code == null || color < 0) continue;
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("Pattern", code);
            copy.put("Color", color);
            out.add(copy);
        }
        return out;
    }

    // ------------------------------------------------------------------ текст

    /** Текст из схематики (тег или строка JSON) в строку JSON для 1.16. */
    @NonNull
    static String textJson(@Nullable Object value, int dataVersion) {
        if (value == null) return "\"\"";
        if (value instanceof String s) {
            if (dataVersion < TEXT_AS_NBT_SINCE) {
                try {
                    new JsonParser().parse(s);
                    return s.isBlank() ? "\"\"" : s;
                } catch (Throwable ignored) {
                }
            }
            return new JsonPrimitive(s).toString();
        }
        return toJson(value).toString();
    }

    @NonNull
    private static JsonElement toJson(@NonNull Object value) {
        if (value instanceof String s) return new JsonPrimitive(s);
        if (value instanceof Byte b) return b == 0 || b == 1 ? new JsonPrimitive(b == 1) : new JsonPrimitive(b);
        if (value instanceof Number n) return new JsonPrimitive(n);
        if (value instanceof Nbt.NbtList list) {
            JsonArray array = new JsonArray();
            for (Object item : list.items) array.add(toJson(item));
            return array;
        }
        Map<String, Object> map = Nbt.compound(value);
        if (map != null) {
            JsonObject object = new JsonObject();
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                if (entry.getValue() == null) continue;
                // Списки с разными типами 26.x хранит как [{"": значение}].
                if (entry.getKey().isEmpty() && map.size() == 1) return toJson(entry.getValue());
                object.add(entry.getKey(), toJson(entry.getValue()));
            }
            return object;
        }
        return new JsonPrimitive(String.valueOf(value));
    }
}
