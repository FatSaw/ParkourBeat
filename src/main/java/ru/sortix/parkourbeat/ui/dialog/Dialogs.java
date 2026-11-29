package ru.sortix.parkourbeat.ui.dialog;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.FloatTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.Protocol1_21_11To26_1;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1;
import lombok.NonNull;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.sortix.parkourbeat.ParkourBeat;
import ru.sortix.parkourbeat.lifecycle.PluginManager;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * НАТИВНЫЕ ОКНА ИГРЫ (диалоги 1.21.6+).
 * <p>
 * Сервер 1.16 о них не знает, поэтому окно собирается здесь и уходит клиенту через
 * ViaVersion готовым пакетом 26.x. Кнопки окна выполняют команду {@code /pbdlg <номер>
 * <ответ>}: по номеру находится, кто ждал ответа, и ему отдаются значения.
 * <p>
 * Номер одноразовый и привязан к игроку: чужой или старый номер ничего не делает.
 */
public final class Dialogs implements PluginManager, Listener {
    public static final String COMMAND = "pbdlg";
    private static final long ANSWER_TTL_MILLIS = 10 * 60 * 1000L;

    private final @NonNull ParkourBeat plugin;
    private final AtomicInteger ids = new AtomicInteger(1);
    private final Map<UUID, Map<Integer, Pending>> pending = new ConcurrentHashMap<>();
    private final @Nullable Command command;

    private record Pending(@NonNull Consumer<String[]> answer, long until) {
    }

    public Dialogs(@NonNull ParkourBeat plugin) {
        this.plugin = plugin;
        Command registered = null;
        try {
            registered = new Command(COMMAND) {
                @Override
                public boolean execute(@NonNull CommandSender sender, @NonNull String label, @NonNull String[] args) {
                    if (sender instanceof Player player) Dialogs.this.answer(player, args);
                    return true;
                }
            };
            registered.setDescription("Ответ из окна игры");
            plugin.getServer().getCommandMap().register("parkourbeat", registered);
        } catch (Throwable t) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Dialogs: command registration failed", t);
            registered = null;
        }
        this.command = registered;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ ответы

    /** Зарегистрировать ответ и получить его номер для команды кнопки. */
    public int expect(@NonNull Player player, @NonNull Consumer<String[]> answer) {
        int id = this.ids.getAndIncrement();
        Map<Integer, Pending> map = this.pending.computeIfAbsent(player.getUniqueId(), $ -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis();
        map.values().removeIf(p -> p.until() < now);
        map.put(id, new Pending(answer, now + ANSWER_TTL_MILLIS));
        return id;
    }

    private void answer(@NonNull Player player, @NonNull String[] args) {
        if (args.length < 1) return;
        int id;
        try {
            id = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            return;
        }
        Map<Integer, Pending> map = this.pending.get(player.getUniqueId());
        if (map == null) return;
        Pending pending = map.remove(id);
        if (pending == null || pending.until() < System.currentTimeMillis()) return;
        try {
            pending.answer().accept(Arrays.copyOfRange(args, 1, args.length));
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Dialog answer failed", t);
        }
    }

    /** Забыть все ответы игрока (окно закрыли, пришёл ответ из другого окна). */
    public void forget(@NonNull Player player) {
        this.pending.remove(player.getUniqueId());
    }

    // ------------------------------------------------------------------ показ

    /** Может ли клиент игрока показать окно (26.x через ViaVersion). */
    public boolean supports(@NonNull Player player) {
        if (this.command == null) return false;
        try {
            if (this.plugin.getServer().getPluginManager().getPlugin("ViaVersion") == null) return false;
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            return connection != null
                && connection.getProtocolInfo().getClientState() == State.PLAY
                && connection.getProtocolInfo().getPipeline().contains(Protocol1_21_11To26_1.class);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Показать окно. false - не получилось, нужен запасной путь (чат). */
    public boolean show(@NonNull Player player, @NonNull CompoundTag dialog) {
        if (!this.supports(player)) return false;
        try {
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_1.SHOW_DIALOG, connection);
            // Окно целиком в пакете, не из реестра. Одним значением-«держателем»: так его
            // ждёт обработчик этого пакета в ViaVersion (он правит в окне тексты).
            packet.write(Types.TRUSTED_COMPOUND_TAG_HOLDER, com.viaversion.viaversion.api.minecraft.Holder.of(dialog));
            packet.scheduleSend(Protocol1_21_11To26_1.class);
            return true;
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Dialog: unable to show", t);
            return false;
        }
    }

    /**
     * Закрыть окно у клиента. Нужно окнам с after_action "wait_for_response": они не
     * закрываются сами, а ждут, что сервер покажет новое окно или закроет это.
     */
    public void close(@NonNull Player player) {
        if (!this.supports(player)) return;
        try {
            UserConnection connection = Via.getAPI().getConnection(player.getUniqueId());
            PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_1.CLEAR_DIALOG, connection);
            packet.scheduleSend(Protocol1_21_11To26_1.class);
        } catch (Throwable t) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Dialog: unable to close", t);
        }
    }

    // ------------------------------------------------------------------ сборка окон

    @NonNull
    public static CompoundTag text(@NonNull String text, @Nullable Integer rgb) {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", text);
        if (rgb != null) tag.putString("color", String.format("#%06X", rgb & 0xFFFFFF));
        tag.putBoolean("italic", false);
        return tag;
    }

    @NonNull
    public static CompoundTag join(@NonNull CompoundTag... parts) {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", "");
        ListTag<CompoundTag> extra = new ListTag<>(CompoundTag.class);
        for (CompoundTag part : parts) extra.add(part);
        tag.put("extra", extra);
        return tag;
    }

    @NonNull
    public static CompoundTag message(@NonNull CompoundTag contents, int width) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "minecraft:plain_message");
        tag.put("contents", contents);
        tag.putInt("width", width);
        return tag;
    }

    @NonNull
    public static CompoundTag slider(@NonNull String key, @NonNull CompoundTag label, float start, float end,
                                     float step, float initial, int width) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "minecraft:number_range");
        tag.putString("key", key);
        tag.put("label", label);
        tag.putFloat("start", start);
        tag.putFloat("end", end);
        if (step > 0) tag.putFloat("step", step);
        float clamped = Math.max(Math.min(start, end), Math.min(Math.max(start, end), initial));
        if (step > 0) clamped = start + Math.round((clamped - start) / step) * step;
        tag.put("initial", new FloatTag(clamped));
        tag.putInt("width", width);
        return tag;
    }

    @NonNull
    public static CompoundTag textInput(@NonNull String key, @NonNull CompoundTag label, @NonNull String initial,
                                        int maxLength, int width) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "minecraft:text");
        tag.putString("key", key);
        tag.put("label", label);
        tag.putString("initial", initial);
        tag.putInt("max_length", maxLength);
        tag.putInt("width", width);
        return tag;
    }

    @NonNull
    public static CompoundTag runCommand(@NonNull String command) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "minecraft:run_command");
        tag.putString("command", command);
        return tag;
    }

    @NonNull
    public static CompoundTag template(@NonNull String template) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", "minecraft:dynamic/run_command");
        tag.putString("template", template);
        return tag;
    }

    @NonNull
    public static CompoundTag button(@NonNull CompoundTag label, @Nullable CompoundTag tooltip, int width,
                                     @Nullable CompoundTag action) {
        CompoundTag tag = new CompoundTag();
        tag.put("label", label);
        if (tooltip != null) tag.put("tooltip", tooltip);
        tag.putInt("width", width);
        if (action != null) tag.put("action", action);
        return tag;
    }

    @NonNull
    public static CompoundTag base(@NonNull String type, @NonNull CompoundTag title, @NonNull List<CompoundTag> body,
                                   @NonNull List<CompoundTag> inputs) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", type);
        tag.put("title", title);
        ListTag<CompoundTag> bodyList = new ListTag<>(CompoundTag.class);
        body.forEach(bodyList::add);
        tag.put("body", bodyList);
        if (!inputs.isEmpty()) {
            ListTag<CompoundTag> inputList = new ListTag<>(CompoundTag.class);
            inputs.forEach(inputList::add);
            tag.put("inputs", inputList);
        }
        tag.putBoolean("can_close_with_escape", true);
        tag.putBoolean("pause", false);
        tag.putString("after_action", "close");
        return tag;
    }

    @NonNull
    public static ListTag<CompoundTag> list(@NonNull List<CompoundTag> tags) {
        ListTag<CompoundTag> list = new ListTag<>(CompoundTag.class);
        tags.forEach(list::add);
        return list;
    }

    @EventHandler
    public void on(@NonNull PlayerQuitEvent event) {
        this.pending.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        if (this.command != null) {
            try {
                this.command.unregister(this.plugin.getServer().getCommandMap());
                this.plugin.getServer().getCommandMap().getKnownCommands().remove(COMMAND);
                this.plugin.getServer().getCommandMap().getKnownCommands().remove("parkourbeat:" + COMMAND);
            } catch (Throwable ignored) {
            }
        }
    }
}
