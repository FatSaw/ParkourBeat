package ru.sortix.parkourbeat.decor;

import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import ru.sortix.parkourbeat.decor.model.BdeModel;
import ru.sortix.parkourbeat.decor.model.Mat;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * МОДЕЛИ BDENGINE В ПОКАЗЕ: части каждой модели и проигрывание её анимации.
 * <p>
 * Модель - один объект декора (его двигают, растягивают, крутят как одно целое), а у
 * клиента это много дисплеев. Здесь из объекта получаются части: матрица части модели
 * умножается на положение, поворот и размер объекта. Анимация общая для всех зрителей
 * (идёт по часам сервера): каждый тик берутся кадры этого тика и рассылаются тем, кто
 * эти части видит, с плавным переходом, как в самой игре.
 */
final class ModelRuntime {
    private static final class State {
        int version = Integer.MIN_VALUE;
        String anim = "";
        List<DecorObject> parts = Collections.emptyList();
        float[][] current;
        int[] interp;
        String[] blocks;
        Integer[] bright;
        @Nullable BdeModel.Animation animation;
        Map<Integer, List<BdeModel.Event>> byTick;
        Map<Integer, List<BdeModel.Sound>> soundsByTick;
        long start;
        int lastT = -1;
        boolean finished;
        long lastSeen;
        World world;
        String key;
        DecorObject object;
    }

    private static final Map<String, Boolean> VALID = new java.util.concurrent.ConcurrentHashMap<>();
    private final DecorManager manager;
    private final Map<DecorObject, State> states = new WeakHashMap<>();
    private long clock = 0;

    ModelRuntime(@NonNull DecorManager manager) {
        this.manager = manager;
    }

    /** Части модели для показа (те же объекты, пока модель не меняли). */
    @NonNull
    List<DecorObject> parts(@NonNull DecorObject o, @NonNull World world, @NonNull String key) {
        BdeModel model = o.model();
        if (model == null) return Collections.emptyList();
        State st = this.states.computeIfAbsent(o, k -> new State());
        st.lastSeen = this.clock;
        st.world = world;
        st.key = key;
        st.object = o;
        int n = model.parts.size();
        boolean animChanged = !o.animation.equals(st.anim);
        if (st.current == null || st.current.length != n || animChanged) {
            st.current = new float[n][];
            st.interp = new int[n];
            st.blocks = new String[n];
            st.bright = new Integer[n];
            for (int i = 0; i < n; i++) {
                BdeModel.Part p = model.parts.get(i);
                st.current[i] = p.matrix;
                st.blocks[i] = p.block;
            }
            st.anim = o.animation;
            st.animation = model.animation(o.animation);
            st.byTick = new HashMap<>();
            st.soundsByTick = new HashMap<>();
            if (st.animation != null) {
                for (BdeModel.Event e : st.animation.events) st.byTick.computeIfAbsent(e.tick, t -> new ArrayList<>()).add(e);
                for (BdeModel.Sound s : st.animation.sounds) st.soundsByTick.computeIfAbsent(s.tick, t -> new ArrayList<>()).add(s);
            }
            st.start = this.clock;
            st.lastT = -1;
            st.finished = false;
            st.version = Integer.MIN_VALUE;
        }
        if (o.animLoop && st.finished) {
            st.finished = false;
            st.start = this.clock;
            st.lastT = -1;
        }
        if (st.version != o.version) {
            float[] rs = this.rotScale(o);
            List<DecorObject> parts = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                BdeModel.Part p = model.parts.get(i);
                DecorObject part = new DecorObject(p.kind == BdeModel.Kind.BLOCK ? DecorObject.Type.BLOCK
                    : p.kind == BdeModel.Kind.ITEM ? DecorObject.Type.ITEM : DecorObject.Type.TEXT);
                part.id = o.id;
                part.x = o.x;
                part.y = o.y;
                part.z = o.z;
                part.block = st.blocks[i];
                part.background = p.background;
                part.parent = o;
                part.part = p;
                part.partIndex = i;
                part.brightnessOverride = st.bright[i];
                part.display = Mat.decompose(Mat.mul(rs, st.current[i]));
                part.version = o.version;
                parts.add(part);
            }
            st.parts = parts;
            st.version = o.version;
        }
        return st.parts;
    }

    @NonNull
    private float[] rotScale(@NonNull DecorObject o) {
        return Mat.rotScale(DecorMath.quaternion(o.yaw, o.pitch, o.roll), o.scaleX, o.scaleY, o.scaleZ);
    }

    /** Каждый тик сервера. */
    void tick() {
        this.clock++;
        if (this.states.isEmpty()) return;
        for (State st : new ArrayList<>(this.states.values())) {
            if (st.animation == null || st.finished || st.object == null) continue;
            if (this.clock - st.lastSeen > 40) continue; // никто не смотрит
            try {
                this.advance(st);
            } catch (Throwable ignored) {
            }
        }
    }

    private void advance(@NonNull State st) {
        DecorObject o = st.object;
        int duration = Math.max(1, st.animation.duration);
        long elapsed = this.clock - st.start;
        int t;
        if (o.animLoop) {
            t = (int) (elapsed % duration);
        } else {
            t = (int) Math.min(elapsed, duration - 1);
            if (elapsed >= duration) st.finished = true;
        }
        if (t == st.lastT) return;
        boolean[] dirty = new boolean[st.parts.size()];
        boolean[] blockDirty = new boolean[st.parts.size()];
        if (t < st.lastT) {
            for (int tick = st.lastT + 1; tick < duration; tick++) this.runTick(st, tick, dirty, blockDirty);
            for (int tick = 0; tick <= t; tick++) this.runTick(st, tick, dirty, blockDirty);
        } else {
            for (int tick = st.lastT + 1; tick <= t; tick++) this.runTick(st, tick, dirty, blockDirty);
        }
        st.lastT = t;
        float[] rs = null;
        for (int i = 0; i < dirty.length; i++) {
            if (!dirty[i]) continue;
            if (rs == null) rs = this.rotScale(o);
            DecorObject part = st.parts.get(i);
            part.display = Mat.decompose(Mat.mul(rs, st.current[i]));
            part.block = st.blocks[i];
            part.brightnessOverride = st.bright[i];
            this.manager.animatePart(st.world, st.key + "/p" + i, part, st.interp[i], blockDirty[i]);
        }
    }

    private void runTick(@NonNull State st, int tick, boolean[] dirty, boolean[] blockDirty) {
        List<BdeModel.Event> events = st.byTick.get(tick);
        if (events != null) {
            for (BdeModel.Event e : events) {
                if (e.part < 0 || e.part >= st.current.length) continue;
                if (e.interp >= 0) st.interp[e.part] = e.interp;
                if (e.matrix != null) {
                    st.current[e.part] = e.matrix;
                    dirty[e.part] = true;
                }
                if (e.block != null && VALID.computeIfAbsent(e.block, b -> DecorPackets.blockData(b) != null)) {
                    st.blocks[e.part] = e.block;
                    dirty[e.part] = true;
                    blockDirty[e.part] = true;
                }
                if (e.brightness != null) {
                    st.bright[e.part] = e.brightness;
                    dirty[e.part] = true;
                }
            }
        }
        List<BdeModel.Sound> sounds = st.soundsByTick.get(tick);
        if (sounds != null && st.world != null) {
            Location at = new Location(st.world, st.object.x, st.object.y, st.object.z);
            for (BdeModel.Sound s : sounds) {
                for (Player player : st.world.getPlayers()) {
                    if (player.getLocation().distanceSquared(at) > 48 * 48) continue;
                    try {
                        player.playSound(at, s.sound.replace("minecraft:", ""), s.volume, s.pitch);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    /** Начать анимацию модели с начала. */
    void restart(@NonNull DecorObject o) {
        State st = this.states.get(o);
        if (st != null) st.anim = "\u0000"; // при следующем показе всё соберётся заново
    }
}
