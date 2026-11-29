package ru.sortix.parkourbeat.decor;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.Quaternion;
import com.viaversion.viaversion.api.minecraft.Vector3f;
import com.viaversion.viaversion.api.minecraft.entities.EntityType;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes1_19_4;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.minecraft.entitydata.types.EntityDataTypes1_19_4;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.Types1_19_4;
import com.viaversion.viaversion.libs.gson.JsonParser;
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.Protocol1_19_3To1_19_4;
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4;
import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.ui.PacketBlockDisplay;
import ru.sortix.parkourbeat.utils.text.PbText;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * ПАКЕТЫ ДЕКОРА: TextDisplay, BlockDisplay и мобы только у клиента.
 * <p>
 * Как {@link ru.sortix.parkourbeat.ui.PacketHologram}: пакеты собираются в формате 1.19.4
 * и уходят в цепочку ViaVersion с шага 1.19.3→1.19.4, дальше ViaVersion сама переводит
 * их под версию игрока. Сервер о сущностях не знает: ни хитбокса, ни трекинга, ни ИИ.
 * Мобы стоят как статуи - у клиента чужие сущности сами не ходят.
 * <p>
 * Любая ошибка ловится и пишется в лог один раз на объект, пакет при этом не уходит -
 * кикнуть игрока она не может.
 */
public final class DecorPackets {
    private DecorPackets() {
    }

    // индексы данных в формате 1.19.4
    private static final int FLAGS = 0, CUSTOM_NAME = 2, NAME_VISIBLE = 3, SILENT = 4, NO_GRAVITY = 5;
    private static final int TRANSLATION = 10, SCALE = 11, LEFT_ROTATION = 12, RIGHT_ROTATION = 13,
        BILLBOARD = 14, BRIGHTNESS = 15, VIEW_RANGE = 16, GLOW_COLOR = 21;
    private static final int BLOCK_STATE = 22;
    private static final int INTERP_START = 8, INTERP_DURATION = 9;
    private static final int ITEM = 22, ITEM_CONTEXT = 23;
    private static final int TEXT = 22, LINE_WIDTH = 23, BACKGROUND = 24, TEXT_OPACITY = 25, STYLE = 26;
    private static final int MOB_FLAGS = 15, AGEABLE_BABY = 16;
    private static final byte FLAG_GLOWING = 0x40;
    /** Полная яркость: свет блоков 15 и неба 15, упакованные как в протоколе. */
    private static final int FULL_BRIGHT = (15 << 4) | (15 << 20);

    private static final java.util.Set<String> WARNED = ConcurrentHashMap.newKeySet();

    /** Мобы, которых показывать нельзя (полоска босса, гигантские хитбоксы и т.п.). */
    private static final java.util.Set<String> FORBIDDEN_MOBS = java.util.Set.of("player", "ender_dragon");

    // ================================================================ подключение

    private static Boolean available;

    public static boolean isAvailable() {
        Boolean cached = available;
        if (cached != null) return cached;
        boolean ok;
        try {
            Class.forName("com.viaversion.viaversion.protocols.v1_19_3to1_19_4.Protocol1_19_3To1_19_4");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        available = ok;
        return ok;
    }

    /** Подключение игрока, если его клиент видит дисплеи (1.19.4+ через ViaVersion). */
    @Nullable
    static UserConnection connection(@NonNull Player player) {
        if (!isAvailable()) return null;
        try {
            UserConnection connection = Via.getManager().getConnectionManager().getConnectedClient(player.getUniqueId());
            if (connection == null || connection.getProtocolInfo() == null
                || connection.getProtocolInfo().getPipeline() == null) return null;
            return connection.getProtocolInfo().getPipeline().contains(Protocol1_19_3To1_19_4.class) ? connection : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean canShowTo(@NonNull Player player) {
        return connection(player) != null;
    }

    // ================================================================ типы

    /** Сущности не-мобы, которые тоже можно ставить декором. */
    private static final java.util.Set<EntityTypes1_19_4> OTHER_ENTITIES = java.util.EnumSet.of(
        EntityTypes1_19_4.BOAT, EntityTypes1_19_4.CHEST_BOAT, EntityTypes1_19_4.MINECART,
        EntityTypes1_19_4.CHEST_MINECART, EntityTypes1_19_4.FURNACE_MINECART, EntityTypes1_19_4.TNT_MINECART,
        EntityTypes1_19_4.HOPPER_MINECART, EntityTypes1_19_4.SPAWNER_MINECART,
        EntityTypes1_19_4.COMMAND_BLOCK_MINECART, EntityTypes1_19_4.END_CRYSTAL);
    /** Породы дерева лодок в 1.19.4 (номер - значение поля «тип лодки»). */
    private static final List<String> BOAT_WOODS = List.of(
        "oak", "spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "mangrove", "bamboo");
    private static final int BOAT_TYPE = 11;

    /** Сущность по имени из /summon: тип 1.19.4 и порода лодки (-1 - не лодка). */
    static final class Resolved {
        final EntityTypes1_19_4 type;
        final int boatWood;

        Resolved(EntityTypes1_19_4 type, int boatWood) {
            this.type = type;
            this.boatWood = boatWood;
        }
    }

    @Nullable
    static Resolved resolve(@Nullable String name) {
        if (name == null) return null;
        String key = name.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("minecraft:")) key = key.substring("minecraft:".length());
        if (FORBIDDEN_MOBS.contains(key)) return null;
        // Лодки: с 1.21.2 у каждой породы своё имя (acacia_boat), в 1.19.4 это BOAT + порода.
        if (key.equals("boat") || key.equals("chest_boat")) {
            return new Resolved(key.equals("boat") ? EntityTypes1_19_4.BOAT : EntityTypes1_19_4.CHEST_BOAT, 0);
        }
        for (String suffix : new String[]{"_chest_boat", "_chest_raft", "_boat", "_raft"}) {
            if (!key.endsWith(suffix)) continue;
            String wood = key.substring(0, key.length() - suffix.length());
            int index = Math.max(0, BOAT_WOODS.indexOf(wood));
            return new Resolved(suffix.contains("chest") ? EntityTypes1_19_4.CHEST_BOAT : EntityTypes1_19_4.BOAT, index);
        }
        try {
            EntityTypes1_19_4 type = EntityTypes1_19_4.valueOf(key.toUpperCase(Locale.ROOT));
            if (type.isAbstractType()) return null;
            if (!type.isOrHasParent(EntityTypes1_19_4.LIVING_ENTITY) && !OTHER_ENTITIES.contains(type)) return null;
            return new Resolved(type, -1);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Тип сущности 1.19.4 по имени из /summon, null - такой нет или её нельзя ставить. */
    @Nullable
    public static EntityTypes1_19_4 mobType(@Nullable String name) {
        Resolved resolved = resolve(name);
        return resolved == null ? null : resolved.type;
    }

    /** Все сущности, которые можно поставить (для подсказок). */
    @NonNull
    public static List<String> mobNames() {
        List<String> out = new ArrayList<>();
        for (EntityTypes1_19_4 type : EntityTypes1_19_4.values()) {
            if (type.isAbstractType()) continue;
            if (!type.isOrHasParent(EntityTypes1_19_4.LIVING_ENTITY) && !OTHER_ENTITIES.contains(type)) continue;
            String key = type.name().toLowerCase(Locale.ROOT);
            if (!FORBIDDEN_MOBS.contains(key)) out.add(key);
        }
        for (String wood : BOAT_WOODS) out.add(wood + "_boat");
        return out;
    }

    /**
     * Блок, который ставит предмет. Через ядро, а не через Material: у новых блоков
     * (ParkourBeatBlocks) Material - заглушка (бледные доски = oak_planks), а настоящий
     * блок знает только сам предмет сервера.
     */
    @Nullable
    public static BlockData blockDataOf(@Nullable org.bukkit.inventory.ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        try {
            String craft = Bukkit.getServer().getClass().getPackage().getName();
            Class<?> craftItem = Class.forName(craft + ".inventory.CraftItemStack");
            Object nmsStack = craftItem.getMethod("asNMSCopy", org.bukkit.inventory.ItemStack.class).invoke(null, stack);
            Object item = nmsStack.getClass().getMethod("getItem").invoke(nmsStack);
            java.lang.reflect.Method getBlock = null;
            for (Class<?> c = item.getClass(); c != null && getBlock == null; c = c.getSuperclass()) {
                if (c.getSimpleName().equals("ItemBlock")) getBlock = c.getMethod("getBlock");
            }
            if (getBlock != null) {
                Object block = getBlock.invoke(item);
                Object state = block.getClass().getMethod("getBlockData").invoke(block);
                Class<?> craftData = Class.forName(craft + ".block.data.CraftBlockData");
                for (java.lang.reflect.Method m : craftData.getMethods()) {
                    if (m.getName().equals("fromData") && m.getParameterCount() == 1) {
                        return (BlockData) m.invoke(null, state);
                    }
                }
            } else {
                return null; // не блок
            }
        } catch (Throwable ignored) {
            // не CraftBukkit 1.16 - по Material
        }
        return stack.getType().isBlock() ? stack.getType().createBlockData() : null;
    }

    @Nullable
    public static BlockData blockData(@NonNull String block) {
        try {
            return Bukkit.createBlockData(block.contains(":") ? block : "minecraft:" + block);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ================================================================ показ

    /**
     * Показать объект игроку.
     *
     * @param highlight подсветка: null - нет, иначе цвет RGB
     * @return false, если показать не вышло (клиент старый, блок/моб не найден)
     */
    public static boolean spawn(@NonNull Player player, int entityId, @NonNull UUID uuid,
                                @NonNull DecorObject o, @Nullable Integer highlight) {
        UserConnection connection = connection(player);
        if (connection == null) return false;
        try {
            int typeId;
            switch (o.type) {
                case TEXT:
                    typeId = EntityTypes1_19_4.TEXT_DISPLAY.getId();
                    break;
                case BLOCK:
                    typeId = EntityTypes1_19_4.BLOCK_DISPLAY.getId();
                    break;
                case ITEM:
                    typeId = EntityTypes1_19_4.ITEM_DISPLAY.getId();
                    break;
                case MODEL:
                    return false; // модель показывается своими частями
                case HITBOX:
                    typeId = EntityTypes1_19_4.INTERACTION.getId();
                    break;
                default:
                    EntityTypes1_19_4 mob = mobType(o.mob);
                    if (mob == null) return false;
                    typeId = mob.getId();
                    break;
            }
            if (o.type == DecorObject.Type.BLOCK && blockState(o) < 0) return false;

            PacketWrapper spawn = PacketWrapper.create(ClientboundPackets1_19_4.ADD_ENTITY, connection);
            spawn.write(Types.VAR_INT, entityId);
            spawn.write(Types.UUID, uuid);
            spawn.write(Types.VAR_INT, typeId);
            spawn.write(Types.DOUBLE, o.x);
            spawn.write(Types.DOUBLE, o.y);
            spawn.write(Types.DOUBLE, o.z);
            // У блока поворот целиком в кватернионе модели, у текста и моба - поворот сущности.
            boolean entityRotation = o.type != DecorObject.Type.BLOCK;
            spawn.write(Types.BYTE, angle(entityRotation ? o.pitch : 0F));
            spawn.write(Types.BYTE, angle(entityRotation ? o.yaw : 0F));
            spawn.write(Types.BYTE, angle(entityRotation ? o.yaw : 0F));
            spawn.write(Types.VAR_INT, 0);
            spawn.write(Types.SHORT, (short) 0);
            spawn.write(Types.SHORT, (short) 0);
            spawn.write(Types.SHORT, (short) 0);
            spawn.scheduleSend(Protocol1_19_3To1_19_4.class);

            sendData(connection, entityId, o, highlight);
            return true;
        } catch (Throwable t) {
            warn("spawn " + o.type + " " + o.id, t);
            return false;
        }
    }

    /** Переслать всё (после правки объекта): положение и данные. */
    public static void update(@NonNull Player player, int entityId, @NonNull DecorObject o, @Nullable Integer highlight) {
        UserConnection connection = connection(player);
        if (connection == null) return;
        try {
            teleport(connection, entityId, o);
            sendData(connection, entityId, o, highlight);
        } catch (Throwable t) {
            warn("update " + o.type + " " + o.id, t);
        }
    }

    /** Только подсветка (наведение, выбор в редакторе). */
    public static void highlight(@NonNull Player player, int entityId, @NonNull DecorObject o, @Nullable Integer highlight) {
        if (o.type == DecorObject.Type.HITBOX) return;
        UserConnection connection = connection(player);
        if (connection == null) return;
        try {
            EntityDataTypes1_19_4 types = Types1_19_4.ENTITY_DATA_TYPES;
            List<EntityData> data = new ArrayList<>();
            if (o.type == DecorObject.Type.TEXT) {
                // У текста контура нет - подсвечивается плашка.
                data.add(new EntityData(BACKGROUND, types.varIntType, background(o, highlight)));
            } else {
                data.add(new EntityData(FLAGS, types.byteType, highlight == null ? (byte) 0 : FLAG_GLOWING));
                if (o.type == DecorObject.Type.BLOCK || o.type == DecorObject.Type.ITEM) {
                    data.add(new EntityData(GLOW_COLOR, types.varIntType, highlight == null ? -1 : highlight));
                }
            }
            send(connection, entityId, data);
        } catch (Throwable t) {
            warn("highlight " + o.type + " " + o.id, t);
        }
    }

    /** Только переставить (зона клика едет за взглядом). */
    public static void move(@NonNull Player player, int entityId, @NonNull DecorObject o) {
        UserConnection connection = connection(player);
        if (connection == null) return;
        try {
            teleport(connection, entityId, o);
        } catch (Throwable t) {
            warn("move", t);
        }
    }

    public static void remove(@NonNull Player player, int[] entityIds) {
        if (entityIds.length == 0) return;
        UserConnection connection = connection(player);
        if (connection == null) return;
        try {
            PacketWrapper remove = PacketWrapper.create(ClientboundPackets1_19_4.REMOVE_ENTITIES, connection);
            remove.write(Types.VAR_INT_ARRAY_PRIMITIVE, entityIds);
            remove.scheduleSend(Protocol1_19_3To1_19_4.class);
        } catch (Throwable t) {
            warn("remove", t);
        }
    }

    // ================================================================ внутреннее

    private static void teleport(@NonNull UserConnection connection, int entityId, @NonNull DecorObject o) throws Exception {
        boolean entityRotation = o.type != DecorObject.Type.BLOCK;
        PacketWrapper move = PacketWrapper.create(ClientboundPackets1_19_4.TELEPORT_ENTITY, connection);
        move.write(Types.VAR_INT, entityId);
        move.write(Types.DOUBLE, o.x);
        move.write(Types.DOUBLE, o.y);
        move.write(Types.DOUBLE, o.z);
        move.write(Types.BYTE, angle(entityRotation ? o.yaw : 0F));
        move.write(Types.BYTE, angle(entityRotation ? o.pitch : 0F));
        move.write(Types.BOOLEAN, false);
        move.scheduleSend(Protocol1_19_3To1_19_4.class);
        if (o.type == DecorObject.Type.MOB) {
            PacketWrapper head = PacketWrapper.create(ClientboundPackets1_19_4.ROTATE_HEAD, connection);
            head.write(Types.VAR_INT, entityId);
            head.write(Types.BYTE, angle(o.yaw));
            head.scheduleSend(Protocol1_19_3To1_19_4.class);
        }
    }

    /** Часть модели: положение уже готово (display), остальное - из части и модели. */
    private static void sendPartData(@NonNull UserConnection connection, int entityId, @NonNull DecorObject o,
                                     @Nullable Integer highlight) throws Exception {
        EntityDataTypes1_19_4 types = Types1_19_4.ENTITY_DATA_TYPES;
        ru.sortix.parkourbeat.decor.model.BdeModel.Part p = o.part;
        DecorObject parent = o.parent;
        List<EntityData> data = new ArrayList<>();
        boolean glowing = highlight != null && o.type != DecorObject.Type.TEXT;
        data.add(new EntityData(FLAGS, types.byteType, glowing ? FLAG_GLOWING : (byte) 0));
        addTransform(data, o.display, o.type == DecorObject.Type.ITEM);
        data.add(new EntityData(BILLBOARD, types.byteType, (byte) (p == null ? 0 : p.billboard)));
        int bright = parent != null && parent.fullBright ? FULL_BRIGHT : o.brightnessOverride != null ? o.brightnessOverride : p == null ? -1 : p.brightness;
        data.add(new EntityData(BRIGHTNESS, types.varIntType, bright));
        data.add(new EntityData(VIEW_RANGE, types.floatType, Math.max(0.1F, parent == null ? 1.5F : parent.viewRange)));
        switch (o.type) {
            case BLOCK:
                data.add(new EntityData(GLOW_COLOR, types.varIntType, highlight == null ? -1 : highlight));
                data.add(new EntityData(BLOCK_STATE, types.blockStateType, Math.max(0, blockState(o))));
                break;
            case ITEM: {
                data.add(new EntityData(GLOW_COLOR, types.varIntType, highlight == null ? -1 : highlight));
                com.viaversion.viaversion.api.minecraft.item.Item item = item1194(p);
                if (item != null) data.add(new EntityData(ITEM, types.itemType, item));
                data.add(new EntityData(ITEM_CONTEXT, types.byteType, (byte) (p == null ? 0 : p.itemContext)));
                break;
            }
            default: {
                Object text;
                try {
                    text = JsonParser.parseString(p == null ? "\"\"" : p.textJson);
                } catch (Exception e) {
                    text = JsonParser.parseString("\"\"");
                }
                data.add(new EntityData(TEXT, types.componentType, text));
                data.add(new EntityData(LINE_WIDTH, types.varIntType, p == null ? 200 : Math.max(10, p.lineWidth)));
                data.add(new EntityData(BACKGROUND, types.varIntType, background(o, highlight)));
                int opacity = p == null ? 255 : p.textOpacity;
                data.add(new EntityData(TEXT_OPACITY, types.byteType, opacity >= 255 ? (byte) -1 : (byte) Math.max(26, opacity)));
                byte style = 0;
                if (p != null && p.shadow) style |= 0x01;
                if (p != null && p.seeThrough) style |= 0x02;
                if (p != null && p.align == 1) style |= 0x08;
                if (p != null && p.align == 2) style |= 0x10;
                data.add(new EntityData(STYLE, types.byteType, style));
                break;
            }
        }
        send(connection, entityId, data);
    }

    /**
     * @param itemDisplay предмет-дисплей: ViaVersion при переходе 1.19.4 - 1.20 сам
     *                    домножает левый поворот предметов на разворот на 180° вокруг Y
     *                    (в 1.20 игра перестала разворачивать их сама). Мы шлём уже
     *                    правильный поворот, поэтому этот разворот заранее снимаем:
     *                    L' = L * Y(-180), а ViaVersion вернёт L' * Y(180) = L.
     */
    private static void addTransform(@NonNull List<EntityData> data, @Nullable float[] d, boolean itemDisplay) {
        EntityDataTypes1_19_4 types = Types1_19_4.ENTITY_DATA_TYPES;
        if (d == null) d = new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0, 1};
        float lx = d[3], ly = d[4], lz = d[5], lw = d[6];
        if (itemDisplay) {
            float x = lz, y = -lw, z = -lx, w = ly;
            lx = x;
            ly = y;
            lz = z;
            lw = w;
        }
        data.add(new EntityData(TRANSLATION, types.vector3FType, new Vector3f(d[0], d[1], d[2])));
        data.add(new EntityData(LEFT_ROTATION, types.quaternionType, new Quaternion(lx, ly, lz, lw)));
        data.add(new EntityData(SCALE, types.vector3FType, new Vector3f(d[7], d[8], d[9])));
        data.add(new EntityData(RIGHT_ROTATION, types.quaternionType, new Quaternion(d[10], d[11], d[12], d[13])));
    }

    /** Кадр анимации части: плавный переход к новому положению (и блоку). */
    public static void animate(@NonNull Player player, int entityId, @NonNull DecorObject o, int interpolation, boolean blockChanged) {
        UserConnection connection = connection(player);
        if (connection == null) return;
        // КАДР НЕ ВЛЕЗАЕТ - ПРОПУСКАЕМ.
        //
        // Каждый кадр несёт положение части целиком, а не разницу, поэтому следующий
        // дошедший кадр сам всё догонит. Если игрок не успевает принимать (слабый
        // интернет, много анимированных моделей вокруг), очередь на отправку росла без
        // конца: пинг уходил в тысячи, и в итоге соединение рвалось. Смену блока не
        // пропускаем никогда: она приходит один раз.
        if (!blockChanged && !writable(connection)) return;
        try {
            EntityDataTypes1_19_4 types = Types1_19_4.ENTITY_DATA_TYPES;
            List<EntityData> data = new ArrayList<>();
            data.add(new EntityData(INTERP_START, types.varIntType, 0));
            data.add(new EntityData(INTERP_DURATION, types.varIntType, Math.max(0, interpolation)));
            addTransform(data, o.display, o.type == DecorObject.Type.ITEM);
            if (blockChanged && o.type == DecorObject.Type.BLOCK) {
                data.add(new EntityData(BLOCK_STATE, types.blockStateType, Math.max(0, blockState(o))));
            }
            if (o.brightnessOverride != null) data.add(new EntityData(BRIGHTNESS, types.varIntType, o.brightnessOverride));
            send(connection, entityId, data);
        } catch (Throwable t) {
            warn("animate", t);
        }
    }

    private static volatile java.lang.reflect.Method getChannel, isWritable;

    /** Успевает ли клиент принимать (netty здесь только через ViaVersion, поэтому отражением). */
    private static boolean writable(@NonNull UserConnection connection) {
        try {
            if (getChannel == null) getChannel = UserConnection.class.getMethod("getChannel");
            Object channel = getChannel.invoke(connection);
            if (channel == null) return true;
            if (isWritable == null) isWritable = Class.forName("io.netty.channel.Channel", false,
                channel.getClass().getClassLoader()).getMethod("isWritable");
            return (Boolean) isWritable.invoke(channel);
        } catch (Throwable t) {
            return true;
        }
    }

    private static final java.util.Map<String, Integer> ITEM_IDS = new ConcurrentHashMap<>();

    @Nullable
    private static com.viaversion.viaversion.api.minecraft.item.Item item1194(@Nullable ru.sortix.parkourbeat.decor.model.BdeModel.Part p) {
        if (p == null) return null;
        int id = ITEM_IDS.computeIfAbsent(p.item, name -> {
            try {
                com.viaversion.viaversion.api.data.FullMappings mappings =
                    com.viaversion.viaversion.protocols.v1_19_3to1_19_4.Protocol1_19_3To1_19_4.MAPPINGS.getFullItemMappings();
                int found = mappings.mappedId(name);
                if (found < 0) found = mappings.mappedId(name.replace("minecraft:", ""));
                return found;
            } catch (Throwable t) {
                return -1;
            }
        });
        if (id < 0) return null;
        com.viaversion.nbt.tag.CompoundTag tag = null;
        if (p.headTexture != null) {
            tag = new com.viaversion.nbt.tag.CompoundTag();
            com.viaversion.nbt.tag.CompoundTag owner = new com.viaversion.nbt.tag.CompoundTag();
            UUID uuid = UUID.nameUUIDFromBytes(p.headTexture.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            owner.put("Id", new com.viaversion.nbt.tag.IntArrayTag(new int[]{
                (int) (uuid.getMostSignificantBits() >> 32), (int) uuid.getMostSignificantBits(),
                (int) (uuid.getLeastSignificantBits() >> 32), (int) uuid.getLeastSignificantBits()}));
            com.viaversion.nbt.tag.CompoundTag properties = new com.viaversion.nbt.tag.CompoundTag();
            com.viaversion.nbt.tag.ListTag<com.viaversion.nbt.tag.CompoundTag> textures =
                new com.viaversion.nbt.tag.ListTag<>(com.viaversion.nbt.tag.CompoundTag.class);
            com.viaversion.nbt.tag.CompoundTag texture = new com.viaversion.nbt.tag.CompoundTag();
            texture.putString("Value", p.headTexture);
            textures.add(texture);
            properties.put("textures", textures);
            owner.put("Properties", properties);
            tag.put("SkullOwner", owner);
        }
        return new com.viaversion.viaversion.api.minecraft.item.DataItem(id, (byte) 1, tag);
    }

    private static void sendData(@NonNull UserConnection connection, int entityId, @NonNull DecorObject o,
                                 @Nullable Integer highlight) throws Exception {
        if (o.display != null) {
            sendPartData(connection, entityId, o, highlight);
            return;
        }
        if (o.type == DecorObject.Type.HITBOX) {
            // зона клика: ширина, высота, «отвечать» (рука игрока машет при клике)
            EntityDataTypes1_19_4 t = Types1_19_4.ENTITY_DATA_TYPES;
            List<EntityData> hit = new ArrayList<>();
            hit.add(new EntityData(8, t.floatType, Math.max(0.1F, o.scaleX)));
            hit.add(new EntityData(9, t.floatType, Math.max(0.1F, o.scaleY)));
            hit.add(new EntityData(10, t.booleanType, true));
            send(connection, entityId, hit);
            return;
        }
        EntityDataTypes1_19_4 types = Types1_19_4.ENTITY_DATA_TYPES;
        List<EntityData> data = new ArrayList<>();
        boolean glowing = highlight != null && o.type != DecorObject.Type.TEXT;
        data.add(new EntityData(FLAGS, types.byteType, glowing ? FLAG_GLOWING : (byte) 0));

        if (o.type == DecorObject.Type.MOB) {
            data.add(new EntityData(SILENT, types.booleanType, true));
            data.add(new EntityData(NO_GRAVITY, types.booleanType, true));
            if (!o.name.isEmpty()) {
                data.add(new EntityData(CUSTOM_NAME, types.optionalComponentType, json(PbText.of(o.name))));
                data.add(new EntityData(NAME_VISIBLE, types.booleanType, true));
            }
            Resolved resolved = resolve(o.mob);
            EntityType type = resolved == null ? null : resolved.type;
            if (resolved != null && resolved.boatWood >= 0) {
                data.add(new EntityData(BOAT_TYPE, types.varIntType, resolved.boatWood));
            }
            if (type != null && type.isOrHasParent(EntityTypes1_19_4.MOB)) {
                data.add(new EntityData(MOB_FLAGS, types.byteType, (byte) 0x01)); // без ИИ
            }
            if (type != null && type.isOrHasParent(EntityTypes1_19_4.ABSTRACT_AGEABLE)) {
                data.add(new EntityData(AGEABLE_BABY, types.booleanType, o.baby));
            }
            send(connection, entityId, data);
            if (type != null && type.isOrHasParent(EntityTypes1_19_4.LIVING_ENTITY)) sendScale(connection, entityId, o.scaleY);
            return;
        }

        float[] q = DecorMath.quaternion(
            o.type == DecorObject.Type.BLOCK ? o.yaw : 0F,
            o.type == DecorObject.Type.BLOCK ? o.pitch : 0F,
            o.roll);
        Vector3f translation;
        if (o.type == DecorObject.Type.BLOCK) {
            // Центр модели - в точку объекта: сдвиг = -R(S * (0.5, 0.5, 0.5)).
            float[] c = DecorMath.rotate(q, 0.5F * o.scaleX, 0.5F * o.scaleY, 0.5F * o.scaleZ);
            translation = new Vector3f(-c[0], -c[1], -c[2]);
        } else {
            translation = new Vector3f(0F, 0F, 0F);
        }
        data.add(new EntityData(TRANSLATION, types.vector3FType, translation));
        data.add(new EntityData(SCALE, types.vector3FType, new Vector3f(o.scaleX, o.scaleY, o.scaleZ)));
        data.add(new EntityData(LEFT_ROTATION, types.quaternionType, new Quaternion(q[0], q[1], q[2], q[3])));
        data.add(new EntityData(RIGHT_ROTATION, types.quaternionType, new Quaternion(0F, 0F, 0F, 1F)));
        data.add(new EntityData(BILLBOARD, types.byteType,
            (byte) (o.type == DecorObject.Type.TEXT ? o.billboard.ordinal() : 0)));
        data.add(new EntityData(BRIGHTNESS, types.varIntType, o.fullBright ? FULL_BRIGHT : -1));
        data.add(new EntityData(VIEW_RANGE, types.floatType, Math.max(0.1F, o.viewRange)));

        if (o.type == DecorObject.Type.BLOCK) {
            data.add(new EntityData(GLOW_COLOR, types.varIntType, highlight == null ? -1 : highlight));
            data.add(new EntityData(BLOCK_STATE, types.blockStateType, blockState(o)));
        } else {
            data.add(new EntityData(TEXT, types.componentType, json(text(o))));
            data.add(new EntityData(LINE_WIDTH, types.varIntType, Math.max(10, o.lineWidth)));
            data.add(new EntityData(BACKGROUND, types.varIntType, background(o, highlight)));
            data.add(new EntityData(TEXT_OPACITY, types.byteType,
                o.textOpacity >= 255 ? (byte) -1 : (byte) Math.max(26, o.textOpacity)));
            byte style = 0;
            if (o.shadow) style |= 0x01;
            if (o.seeThrough) style |= 0x02;
            if (o.align == DecorObject.Align.LEFT) style |= 0x08;
            if (o.align == DecorObject.Align.RIGHT) style |= 0x10;
            data.add(new EntityData(STYLE, types.byteType, style));
        }
        send(connection, entityId, data);
    }

    /**
     * Размер сущности (атрибут scale, 1.20.5+). Пакет собирается сразу в формате 1.20.5:
     * в 1.19.4, где живёт остальной декор, такого атрибута ещё нет.
     */
    private static void sendScale(@NonNull UserConnection connection, int entityId, float scale) {
        try {
            if (!connection.getProtocolInfo().getPipeline().contains(
                com.viaversion.viaversion.protocols.v1_20_3to1_20_5.Protocol1_20_3To1_20_5.class)) return;
            PacketWrapper packet = PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_20_3to1_20_5.packet.ClientboundPackets1_20_5.UPDATE_ATTRIBUTES, connection);
            packet.write(Types.VAR_INT, entityId);
            packet.write(Types.VAR_INT, 1);
            packet.write(Types.VAR_INT, com.viaversion.viaversion.protocols.v1_20_3to1_20_5.data.Attributes1_20_5.keyToId("generic.scale"));
            packet.write(Types.DOUBLE, (double) Math.max(0.0625F, Math.min(16F, scale)));
            packet.write(Types.VAR_INT, 0);
            packet.scheduleSend(com.viaversion.viaversion.protocols.v1_20_3to1_20_5.Protocol1_20_3To1_20_5.class);
        } catch (Throwable t) {
            warn("mob scale", t);
        }
    }

    private static void send(@NonNull UserConnection connection, int entityId, @NonNull List<EntityData> data) throws Exception {
        PacketWrapper meta = PacketWrapper.create(ClientboundPackets1_19_4.SET_ENTITY_DATA, connection);
        meta.write(Types.VAR_INT, entityId);
        meta.write(Types1_19_4.ENTITY_DATA_LIST, data);
        meta.scheduleSend(Protocol1_19_3To1_19_4.class);
    }

    /** Плашка текста: при подсветке - цвет подсветки поверх (полупрозрачный). */
    private static int background(@NonNull DecorObject o, @Nullable Integer highlight) {
        // Выбор в редакторе фон не трогает: иначе выбранный текст показывал жёлтую
        // плашку вместо своего фона, и новый фон было видно только после выхода.
        if (highlight == null || highlight == DecorManager.SELECTION_COLOR) return o.background;
        return 0x55000000 | (highlight & 0xFFFFFF);
    }

    @NonNull
    static Component text(@NonNull DecorObject o) {
        String[] lines = o.text.split("\n", -1);
        Component out = Component.empty();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out = out.append(Component.newline());
            out = out.append(PbText.of(lines[i]));
        }
        return out;
    }

    /** Строки текста без цветов и тегов (для примерного размера). */
    @NonNull
    static String[] plainLines(@NonNull DecorObject o) {
        String plain = o.text
            .replaceAll("&#[0-9a-fA-F]{6}", "")
            .replaceAll("[&§][0-9a-fk-orA-FK-OR]", "")
            .replaceAll("<i:[^>]*>", "#")
            .replaceAll("<[^>]*>", "");
        return plain.split("\n", -1);
    }

    private static Object json(@NonNull Component component) {
        return JsonParser.parseString(GsonComponentSerializer.gson().serialize(component));
    }

    private static final java.util.Map<String, Integer> STATES = new ConcurrentHashMap<>();

    private static int blockState(@NonNull DecorObject o) {
        return STATES.computeIfAbsent(o.block, block -> {
            BlockData data = blockData(block);
            return data == null ? -1 : PacketBlockDisplay.blockState1194(data);
        });
    }

    private static byte angle(float degrees) {
        return (byte) Math.floor(degrees * 256.0F / 360.0F);
    }

    private static void warn(@NonNull String what, @NonNull Throwable t) {
        if (WARNED.add(what)) Bukkit.getLogger().log(Level.WARNING, "[ParkourBeat] Decor " + what + " failed", t);
    }
}
