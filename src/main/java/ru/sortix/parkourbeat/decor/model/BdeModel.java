package ru.sortix.parkourbeat.decor.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import lombok.NonNull;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * ГОТОВАЯ МОДЕЛЬ ИЗ BDENGINE (block-display.com): набор дисплеев одной модели и их анимации.
 * <p>
 * Модель неизменяемая и общая для всех копий объекта декора. Матрицы частей - в своей
 * системе модели (как в экспорте); где модель стоит в мире, решает объект декора.
 * Хранится в файле уровня одной строкой: JSON, сжатый gzip, в Base64.
 */
public final class BdeModel {
    public static final int MAX_PARTS = 4000;
    public static final int MAX_EVENTS = 400_000;

    public enum Kind { BLOCK, ITEM, TEXT }

    public static final class Part {
        public Kind kind = Kind.BLOCK;
        /** Блок как в /setblock: {@code minecraft:oak_stairs[facing=east]}. */
        public String block = "minecraft:stone";
        public String item = "minecraft:stone";
        /** Текстура головы (Base64 из профиля), null - не голова. */
        public @Nullable String headTexture;
        /** Вид предмета (item_display): 0 none ... 5 head ... 8 fixed. */
        public int itemContext = 0;
        public String textJson = "\"\"";
        public int lineWidth = 200;
        public int background = 0x40000000;
        public int textOpacity = 255;
        public boolean shadow = false;
        public boolean seeThrough = false;
        /** 0 по центру, 1 влево, 2 вправо. */
        public int align = 0;
        /** 0 fixed, 1 vertical, 2 horizontal, 3 center. */
        public int billboard = 0;
        /** Яркость как в пакете ((block << 4) | (sky << 20)), -1 - как в мире. */
        public int brightness = -1;
        public float[] matrix = Mat.identity();
        public List<String> tags = new ArrayList<>();
        /** Номер состояния блока у клиента (считается один раз). */
        public transient int stateId = Integer.MIN_VALUE;
    }

    /** Кадр анимации одной части. */
    public static final class Event {
        public int tick;
        public int part;
        public @Nullable float[] matrix;
        /** Новая длительность плавного перехода, -1 - не менялась. */
        public int interp = -1;
        public @Nullable String block;
        public @Nullable Integer brightness;
    }

    public static final class Sound {
        public int tick;
        public String sound;
        public float volume = 1F;
        public float pitch = 1F;
    }

    public static final class Animation {
        public String key = "";
        public String name = "";
        public int duration = 0;
        public List<Event> events = new ArrayList<>();
        public List<Sound> sounds = new ArrayList<>();
    }

    public final List<Part> parts = new ArrayList<>();
    public final List<Animation> animations = new ArrayList<>();
    /** Габариты в системе модели: minX minY minZ maxX maxY maxZ. */
    public float[] bounds = {0, 0, 0, 1, 1, 1};
    /** Сколько частей пропущено при разборе (неизвестные блоки, предметы). */
    public transient int skipped = 0;

    @Nullable
    public Animation animation(@Nullable String key) {
        if (key == null || key.isEmpty()) return null;
        for (Animation a : this.animations) if (a.key.equals(key)) return a;
        return null;
    }

    /** Коротко для лога: сколько каких частей и блоков. */
    @NonNull
    public String summary() {
        Map<String, Integer> blocks = new TreeMap<>();
        int items = 0, texts = 0;
        for (Part p : this.parts) {
            if (p.kind == Kind.BLOCK) blocks.merge(p.block, 1, Integer::sum);
            else if (p.kind == Kind.ITEM) items++;
            else texts++;
        }
        return this.parts.size() + " parts (items " + items + ", texts " + texts + "), anims " + this.animations.size()
            + ", skipped " + this.skipped + ", blocks " + blocks;
    }

    // ================================================================ разбор ответа BDEngine

    /**
     * Разобрать ответ {@code /server-api}. {@code validBlock} проверяет блок на этом
     * сервере (неизвестные блоки пропускаются).
     */
    @NonNull
    public static BdeModel fromApi(@NonNull JsonObject root, @NonNull java.util.function.Predicate<String> validBlock) {
        JsonObject content = root.has("content") && root.get("content").isJsonObject() ? root.getAsJsonObject("content") : root;
        BdeModel model = new BdeModel();
        if (content.has("passengers") && content.get("passengers").isJsonArray()) {
            for (JsonElement element : content.getAsJsonArray("passengers")) {
                if (!element.isJsonPrimitive()) continue;
                String snbt = element.getAsString().trim();
                if (snbt.isEmpty()) continue;
                Object parsed = Snbt.parse("[" + snbt + "]");
                for (Object entity : Snbt.list(parsed)) model.addEntity(Snbt.map(entity), validBlock);
            }
        }
        if (model.parts.isEmpty()) throw new IllegalArgumentException("в модели нет частей");
        model.computeBounds();

        JsonObject datapack = content.has("datapack") && content.get("datapack").isJsonObject() ? content.getAsJsonObject("datapack") : null;
        JsonObject meta = content.has("meta") && content.get("meta").isJsonObject() ? content.getAsJsonObject("meta") : null;
        if (datapack != null) model.readAnimations(datapack, meta);
        return model;
    }

    private void addEntity(@Nullable Map<String, Object> e, @NonNull java.util.function.Predicate<String> validBlock) {
        if (e == null) return;
        String id = Snbt.str(e.get("id"), "").toLowerCase(Locale.ROOT).replace("minecraft:", "");
        Part part = null;
        switch (id) {
            case "block_display": {
                Map<String, Object> state = Snbt.map(any(e, "block_state"));
                if (state != null) {
                    String block = blockString(state);
                    if (block == null) {
                        this.skipped++;
                    } else if (validBlock.test(block)) {
                        part = new Part();
                        part.kind = Kind.BLOCK;
                        part.block = block;
                    } else {
                        String bare = block.replaceAll("\\[.*", "");
                        if (validBlock.test(bare)) {
                            part = new Part();
                            part.kind = Kind.BLOCK;
                            part.block = bare;
                        } else {
                            this.skipped++;
                        }
                    }
                }
                break;
            }
            case "item_display": {
                Map<String, Object> item = Snbt.map(e.get("item"));
                if (item != null) {
                    part = new Part();
                    part.kind = Kind.ITEM;
                    String itemId = Snbt.str(item.get("id"), "minecraft:stone");
                    part.item = itemId.contains(":") ? itemId : "minecraft:" + itemId;
                    part.headTexture = findTexture(item);
                    part.itemContext = itemContext(Snbt.str(e.get("item_display"), "none"));
                }
                break;
            }
            case "text_display": {
                part = new Part();
                part.kind = Kind.TEXT;
                part.textJson = textJson(e.get("text"));
                part.lineWidth = (int) Snbt.num(e.get("line_width"), 200);
                part.background = (int) (long) Snbt.num(e.get("background"), 0x40000000);
                int opacity = (int) Snbt.num(e.get("text_opacity"), -1);
                part.textOpacity = opacity < 0 ? opacity + 256 : opacity;
                part.shadow = Snbt.num(e.get("shadow"), 0) != 0;
                part.seeThrough = Snbt.num(e.get("see_through"), 0) != 0;
                String align = Snbt.str(e.get("alignment"), "center");
                part.align = align.equals("left") ? 1 : align.equals("right") ? 2 : 0;
                break;
            }
            default:
                break;
        }
        if (part != null) {
            part.matrix = matrix(e.get("transformation"));
            part.brightness = brightness(e.get("brightness"));
            String billboard = Snbt.str(e.get("billboard"), "fixed");
            part.billboard = billboard.equals("vertical") ? 1 : billboard.equals("horizontal") ? 2 : billboard.equals("center") ? 3 : 0;
            List<Object> tags = Snbt.list(e.get("Tags"));
            if (tags != null) for (Object tag : tags) part.tags.add(String.valueOf(tag));
            if (this.parts.size() >= MAX_PARTS) throw new IllegalArgumentException("слишком много частей (больше " + MAX_PARTS + ")");
            this.parts.add(part);
        }
        List<Object> passengers = Snbt.list(e.get("Passengers"));
        if (passengers != null) for (Object p : passengers) this.addEntity(Snbt.map(p), validBlock);
    }

    /** Значение по ключу без учёта регистра (Name / name). */
    @Nullable
    private static Object any(@NonNull Map<String, Object> map, @NonNull String key) {
        Object direct = map.get(key);
        if (direct != null) return direct;
        for (Map.Entry<String, Object> e : map.entrySet()) if (e.getKey().equalsIgnoreCase(key)) return e.getValue();
        return null;
    }

    @Nullable
    private static String blockString(@NonNull Map<String, Object> state) {
        Object rawName = any(state, "Name");
        if (rawName == null) {
            // запасной путь: первая строка вида minecraft:что-то
            for (Object v : state.values()) {
                if (v instanceof String && ((String) v).contains(":")) {
                    rawName = v;
                    break;
                }
            }
        }
        if (rawName == null) return null;
        String name = String.valueOf(rawName).trim().toLowerCase(Locale.ROOT);
        if (!name.contains(":")) name = "minecraft:" + name;
        Map<String, Object> props = Snbt.map(any(state, "Properties"));
        if (props == null || props.isEmpty()) return name;
        StringBuilder out = new StringBuilder(name).append('[');
        boolean first = true;
        for (Map.Entry<String, Object> p : props.entrySet()) {
            if (!first) out.append(',');
            first = false;
            out.append(p.getKey()).append('=').append(p.getValue());
        }
        return out.append(']').toString();
    }

    @Nullable
    private static String findTexture(@Nullable Object o) {
        if (o instanceof Map) {
            Map<String, Object> m = Snbt.map(o);
            for (String key : new String[]{"value", "Value"}) {
                Object v = m.get(key);
                if (v instanceof String && ((String) v).length() > 40) return (String) v;
            }
            for (Object v : m.values()) {
                String found = findTexture(v);
                if (found != null) return found;
            }
        } else if (o instanceof List) {
            for (Object v : Snbt.list(o)) {
                String found = findTexture(v);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static int itemContext(@NonNull String name) {
        String[] names = {"none", "thirdperson_lefthand", "thirdperson_righthand", "firstperson_lefthand",
            "firstperson_righthand", "head", "gui", "ground", "fixed"};
        for (int i = 0; i < names.length; i++) if (names[i].equals(name)) return i;
        return 0;
    }

    /** Текст в JSON-компонент: строкой с JSON (до 1.21.5) или SNBT-компонентом (с 1.21.5). */
    @NonNull
    private static String textJson(@Nullable Object text) {
        if (text == null) return "\"\"";
        if (text instanceof String) {
            String s = ((String) text).trim();
            if (s.startsWith("{") || s.startsWith("[") || s.startsWith("\"")) {
                try {
                    return new JsonParser().parse(s).toString();
                } catch (Exception ignored) {
                }
            }
            return new JsonPrimitive((String) text).toString();
        }
        return toJson(text).toString();
    }

    @NonNull
    private static JsonElement toJson(@Nullable Object o) {
        if (o instanceof Map) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, Object> e : Snbt.map(o).entrySet()) {
                Object v = e.getValue();
                // в SNBT логические часто числом: bold:1b
                if (v instanceof Number && (e.getKey().equals("bold") || e.getKey().equals("italic")
                    || e.getKey().equals("underlined") || e.getKey().equals("strikethrough") || e.getKey().equals("obfuscated"))) {
                    out.addProperty(e.getKey(), ((Number) v).intValue() != 0);
                } else {
                    out.add(e.getKey(), toJson(v));
                }
            }
            return out;
        }
        if (o instanceof List) {
            JsonArray out = new JsonArray();
            for (Object v : Snbt.list(o)) out.add(toJson(v));
            return out;
        }
        if (o instanceof Number) return new JsonPrimitive((Number) o);
        if (o instanceof Boolean) return new JsonPrimitive((Boolean) o);
        return new JsonPrimitive(String.valueOf(o));
    }

    private static int brightness(@Nullable Object o) {
        Map<String, Object> m = Snbt.map(o);
        if (m == null) return -1;
        int block = (int) Snbt.num(m.get("block"), 0);
        int sky = (int) Snbt.num(m.get("sky"), 0);
        return (block << 4) | (sky << 20);
    }

    /** transformation: 16 чисел по строкам или {translation, left_rotation, scale, right_rotation}. */
    @NonNull
    static float[] matrix(@Nullable Object o) {
        List<Object> list = Snbt.list(o);
        if (list != null && list.size() == 16) {
            float[] m = new float[16];
            for (int i = 0; i < 16; i++) m[i] = (float) Snbt.num(list.get(i), i % 5 == 0 ? 1 : 0);
            return m;
        }
        Map<String, Object> map = Snbt.map(o);
        if (map == null) return Mat.identity();
        float[] t = vec(map.get("translation"), 0);
        float[] s = vec(map.get("scale"), 1);
        float[] l = quat(map.get("left_rotation"));
        float[] r = quat(map.get("right_rotation"));
        float[] lm = Mat.rotScale(l, 1, 1, 1);
        float[] sm = Mat.rotScale(new float[]{0, 0, 0, 1}, s[0], s[1], s[2]);
        float[] rm = Mat.rotScale(r, 1, 1, 1);
        float[] m = Mat.mul(Mat.mul(lm, sm), rm);
        m[3] = t[0];
        m[7] = t[1];
        m[11] = t[2];
        return m;
    }

    private static float[] vec(@Nullable Object o, float def) {
        List<Object> list = Snbt.list(o);
        if (list == null || list.size() < 3) return new float[]{def, def, def};
        return new float[]{(float) Snbt.num(list.get(0), def), (float) Snbt.num(list.get(1), def), (float) Snbt.num(list.get(2), def)};
    }

    private static float[] quat(@Nullable Object o) {
        List<Object> list = Snbt.list(o);
        if (list != null && list.size() == 4) {
            return new float[]{(float) Snbt.num(list.get(0), 0), (float) Snbt.num(list.get(1), 0),
                (float) Snbt.num(list.get(2), 0), (float) Snbt.num(list.get(3), 1)};
        }
        Map<String, Object> map = Snbt.map(o);
        if (map != null && map.containsKey("angle")) {
            float[] axis = vec(map.get("axis"), 0);
            double angle = Snbt.num(map.get("angle"), 0);
            double len = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2]);
            if (len < 1.0E-9) return new float[]{0, 0, 0, 1};
            double s = Math.sin(angle / 2) / len;
            return new float[]{(float) (axis[0] * s), (float) (axis[1] * s), (float) (axis[2] * s), (float) Math.cos(angle / 2)};
        }
        return new float[]{0, 0, 0, 1};
    }

    private void computeBounds() {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Part p : this.parts) {
            float lo = p.kind == Kind.BLOCK ? 0F : -0.5F;
            float hi = p.kind == Kind.BLOCK ? 1F : 0.5F;
            for (int i = 0; i < 8; i++) {
                float[] c = Mat.apply(p.matrix, (i & 1) == 0 ? lo : hi, (i & 2) == 0 ? lo : hi, (i & 4) == 0 ? lo : hi);
                for (int k = 0; k < 3; k++) {
                    b[k] = Math.min(b[k], c[k]);
                    b[k + 3] = Math.max(b[k + 3], c[k]);
                }
            }
        }
        this.bounds = b;
    }

    /**
     * Блоки, которых нет на сервере: без свойств, если так есть, иначе воздух
     * (часть пропадает, но номера частей для анимаций остаются прежними).
     */
    public void fixBlocks(@NonNull java.util.function.Predicate<String> valid) {
        for (Part p : this.parts) {
            if (p.kind != Kind.BLOCK) continue;
            String fixed = fixBlock(p.block, valid);
            if (fixed == null) {
                p.block = "minecraft:air";
                this.skipped++;
            } else {
                p.block = fixed;
            }
        }
        for (Animation a : this.animations) {
            for (Event e : a.events) if (e.block != null) e.block = fixBlock(e.block, valid);
        }
    }

    /** Переименованные в новых версиях блоки: новое имя - имя на этом сервере. */
    private static final Map<String, String> RENAMED = new HashMap<>();

    static {
        RENAMED.put("minecraft:iron_chain", "minecraft:chain");
        RENAMED.put("minecraft:short_grass", "minecraft:grass");
        RENAMED.put("minecraft:dirt_path", "minecraft:grass_path");
    }

    @Nullable
    private static String fixBlock(@NonNull String block, @NonNull java.util.function.Predicate<String> valid) {
        if (valid.test(block)) return block;
        String name = block.replaceAll("\\[.*", "");
        String props = block.length() > name.length() ? block.substring(name.length()) : "";
        String renamed = RENAMED.get(name);
        if (renamed != null) {
            if (!props.isEmpty() && valid.test(renamed + props)) return renamed + props;
            if (valid.test(renamed)) return renamed;
        }
        if (valid.test(name)) return name;
        return null;
    }

    // ================================================================ анимации

    private static final Pattern TAG = Pattern.compile("tag=!?([A-Za-z0-9_.+\\-]+)");

    private void readAnimations(@NonNull JsonObject datapack, @Nullable JsonObject meta) {
        Map<String, Integer> byTag = new HashMap<>();
        for (int i = 0; i < this.parts.size(); i++) {
            for (String tag : this.parts.get(i).tags) byTag.putIfAbsent(tag, i);
        }
        JsonObject animMeta = meta != null && meta.has("animations") && meta.get("animations").isJsonObject() ? meta.getAsJsonObject("animations") : null;
        JsonObject soundMeta = meta != null && meta.has("sounds") && meta.get("sounds").isJsonObject() ? meta.getAsJsonObject("sounds") : null;
        Map<String, Animation> out = new java.util.LinkedHashMap<>();
        int total = 0;
        if (datapack.has("anim_keyframes") && datapack.get("anim_keyframes").isJsonObject()) {
            for (Map.Entry<String, JsonElement> anim : datapack.getAsJsonObject("anim_keyframes").entrySet()) {
                if (!anim.getValue().isJsonObject()) continue;
                Animation a = out.computeIfAbsent(anim.getKey(), k -> new Animation());
                a.key = anim.getKey();
                int step = 2;
                if (animMeta != null && animMeta.has(a.key) && animMeta.get(a.key).isJsonObject()) {
                    JsonObject m = animMeta.getAsJsonObject(a.key);
                    if (m.has("name")) a.name = m.get("name").getAsString();
                    if (m.has("durationTicks")) a.duration = m.get("durationTicks").getAsInt();
                    if (m.has("stepTicks")) step = Math.max(1, m.get("stepTicks").getAsInt());
                }
                TreeMap<Integer, JsonArray> frames = sorted(anim.getValue().getAsJsonObject());
                for (Map.Entry<Integer, JsonArray> frame : frames.entrySet()) {
                    int tick = frame.getKey() * step;
                    for (JsonElement cmd : frame.getValue()) {
                        if (!cmd.isJsonPrimitive()) continue;
                        Event event = parseCommand(cmd.getAsString(), byTag);
                        if (event == null) continue;
                        event.tick = tick;
                        a.events.add(event);
                        if (++total > MAX_EVENTS) throw new IllegalArgumentException("слишком длинная анимация");
                    }
                    a.duration = Math.max(a.duration, tick + 1);
                }
            }
        }
        if (datapack.has("sound_keyframes") && datapack.get("sound_keyframes").isJsonObject()) {
            for (Map.Entry<String, JsonElement> seq : datapack.getAsJsonObject("sound_keyframes").entrySet()) {
                if (!seq.getValue().isJsonObject()) continue;
                // Звуки обычно лежат под тем же ключом, что и анимация.
                Animation a = out.get(seq.getKey());
                if (a == null) continue;
                int step = 2;
                if (soundMeta != null && soundMeta.has(seq.getKey()) && soundMeta.get(seq.getKey()).isJsonObject()) {
                    JsonObject m = soundMeta.getAsJsonObject(seq.getKey());
                    if (m.has("stepTicks")) step = Math.max(1, m.get("stepTicks").getAsInt());
                }
                for (Map.Entry<Integer, JsonArray> frame : sorted(seq.getValue().getAsJsonObject()).entrySet()) {
                    for (JsonElement cmd : frame.getValue()) {
                        if (!cmd.isJsonPrimitive()) continue;
                        Sound sound = parseSound(cmd.getAsString());
                        if (sound == null) continue;
                        sound.tick = frame.getKey() * step;
                        a.sounds.add(sound);
                    }
                }
            }
        }
        for (Animation a : out.values()) {
            if (a.events.isEmpty()) continue;
            if (a.name.isEmpty()) a.name = a.key;
            a.duration = Math.max(1, a.duration);
            this.animations.add(a);
        }
    }

    private static TreeMap<Integer, JsonArray> sorted(@NonNull JsonObject frames) {
        TreeMap<Integer, JsonArray> out = new TreeMap<>();
        for (Map.Entry<String, JsonElement> f : frames.entrySet()) {
            try {
                if (f.getValue().isJsonArray()) out.put(Integer.parseInt(f.getKey().trim()), f.getValue().getAsJsonArray());
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** {@code [execute ... run] data merge entity <цель> {...}} или {@code data modify entity <цель> <поле> set value <...>}. */
    @Nullable
    private static Event parseCommand(@NonNull String cmd, @NonNull Map<String, Integer> byTag) {
        Matcher tag = TAG.matcher(cmd);
        Integer part = null;
        while (tag.find() && part == null) part = byTag.get(tag.group(1));
        if (part == null) return null;
        Event event = new Event();
        event.part = part;
        try {
            int merge = cmd.indexOf("data merge entity ");
            if (merge >= 0) {
                int brace = afterTarget(cmd, merge + "data merge entity ".length());
                Map<String, Object> nbt = Snbt.map(Snbt.parsePrefix(cmd, brace));
                if (nbt == null) return null;
                apply(event, nbt);
            } else {
                int modify = cmd.indexOf("data modify entity ");
                if (modify < 0) return null;
                int from = afterTarget(cmd, modify + "data modify entity ".length());
                String rest = cmd.substring(from).trim();
                int space = rest.indexOf(' ');
                if (space < 0) return null;
                String path = rest.substring(0, space);
                int value = rest.indexOf("set value ");
                if (value < 0) return null;
                Object v = Snbt.parsePrefix(rest, value + "set value ".length());
                Map<String, Object> nbt = new HashMap<>();
                nbt.put(path, v);
                apply(event, nbt);
            }
        } catch (Exception e) {
            return null;
        }
        if (event.matrix == null && event.interp < 0 && event.block == null && event.brightness == null) return null;
        return event;
    }

    /** Индекс после цели команды (@e[...] / @s / имя). */
    private static int afterTarget(@NonNull String cmd, int from) {
        int i = from;
        while (i < cmd.length() && cmd.charAt(i) == ' ') i++;
        if (i < cmd.length() && cmd.charAt(i) == '@') {
            i += 2;
            if (i < cmd.length() && cmd.charAt(i) == '[') {
                int depth = 0;
                for (; i < cmd.length(); i++) {
                    char c = cmd.charAt(i);
                    if (c == '[') depth++;
                    else if (c == ']' && --depth == 0) {
                        i++;
                        break;
                    }
                }
            }
        } else {
            while (i < cmd.length() && cmd.charAt(i) != ' ') i++;
        }
        while (i < cmd.length() && cmd.charAt(i) == ' ') i++;
        return i;
    }

    private static void apply(@NonNull Event event, @NonNull Map<String, Object> nbt) {
        if (nbt.containsKey("transformation")) event.matrix = matrix(nbt.get("transformation"));
        if (nbt.containsKey("interpolation_duration")) event.interp = (int) Snbt.num(nbt.get("interpolation_duration"), 0);
        Map<String, Object> state = Snbt.map(nbt.get("block_state"));
        if (state != null) event.block = blockString(state);
        if (nbt.containsKey("brightness")) event.brightness = brightness(nbt.get("brightness"));
    }

    @Nullable
    private static Sound parseSound(@NonNull String cmd) {
        int at = cmd.indexOf("playsound ");
        if (at < 0) return null;
        String[] t = cmd.substring(at + "playsound ".length()).trim().split("\\s+");
        if (t.length < 1) return null;
        Sound sound = new Sound();
        sound.sound = t[0];
        // playsound <звук> <источник> <цель> [x y z] [громкость] [высота]
        try {
            if (t.length >= 7) sound.volume = Float.parseFloat(t[6]);
            if (t.length >= 8) sound.pitch = Float.parseFloat(t[7]);
        } catch (NumberFormatException ignored) {
        }
        return sound;
    }

    // ================================================================ хранение

    private static final Gson GSON = new GsonBuilder().create();

    @NonNull
    public String serialize() {
        JsonObject root = new JsonObject();
        root.addProperty("v", 1);
        JsonArray b = new JsonArray();
        for (float f : this.bounds) b.add(f);
        root.add("bounds", b);
        JsonArray parts = new JsonArray();
        for (Part p : this.parts) parts.add(GSON.toJsonTree(p));
        root.add("parts", parts);
        JsonArray anims = new JsonArray();
        for (Animation a : this.animations) anims.add(GSON.toJsonTree(a));
        root.add("anims", anims);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (Writer w = new OutputStreamWriter(new GZIPOutputStream(bytes), StandardCharsets.UTF_8)) {
                w.write(root.toString());
            }
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    public static BdeModel deserialize(@NonNull String data) {
        try {
            byte[] raw = Base64.getDecoder().decode(data);
            JsonObject root;
            try (Reader r = new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(raw)), StandardCharsets.UTF_8)) {
                root = new JsonParser().parse(r).getAsJsonObject();
            }
            BdeModel model = new BdeModel();
            JsonArray b = root.getAsJsonArray("bounds");
            if (b != null && b.size() == 6) for (int i = 0; i < 6; i++) model.bounds[i] = b.get(i).getAsFloat();
            for (JsonElement e : root.getAsJsonArray("parts")) model.parts.add(GSON.fromJson(e, Part.class));
            if (root.has("anims")) for (JsonElement e : root.getAsJsonArray("anims")) model.animations.add(GSON.fromJson(e, Animation.class));
            for (Part p : model.parts) {
                if (p.matrix == null || p.matrix.length != 16) p.matrix = Mat.identity();
                if (p.tags == null) p.tags = Collections.emptyList();
                p.stateId = Integer.MIN_VALUE;
            }
            return model;
        } catch (Exception e) {
            throw new IllegalArgumentException("битая модель", e);
        }
    }
}
