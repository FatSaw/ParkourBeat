package ru.sortix.parkourbeat.game.movement;

import lombok.Getter;
import lombok.NonNull;
import org.bukkit.Location;
import org.bukkit.util.Vector;
import ru.sortix.parkourbeat.levels.DirectionChecker;
import ru.sortix.parkourbeat.levels.Waypoint;

import java.util.List;

public class MovementAccuracyChecker {

    private static final double MAX_ALLOW_OFFSET = 0.1;

    /**
     * Насколько сужается коридор "прощаемого" отклонения от пути за каждую единицу
     * сложности сверх 1.0. При сложности 9 коридор сжимается в 5 раз.
     */
    private static final double CORRIDOR_TIGHTEN_PER_LEVEL = 0.5D;
    /**
     * Насколько сильнее штрафуется каждый блок отклонения за каждую единицу сложности
     * сверх 1.0. При сложности 9 штраф в 7 раз больнее: игроку кажется, что он идёт
     * чётко по пути, а точность всё равно проседает.
     */
    private static final double PENALTY_GROW_PER_LEVEL = 0.75D;

    private final @NonNull List<Waypoint> waypoints;
    private final @NonNull DirectionChecker directionChecker;
    /** Множитель сложности уровня, выставленный строителем в редакторе. */
    private final double difficultyMultiplier;
    private final double allowedOffset;
    private final double deviationPenalty;
    @Getter
    private double accuracy;
    private int currentSegment;
    /** Сколько пройдено по горизонтали (в блоках) - вес, на который делится отклонение. */
    private double totalSteps;
    private double totalOffset;
    private boolean hasLast;
    private double lastX, lastZ;
    private int thinFootingSteps;
    private int airSteps;

    /** Половина ширины игрока: тело ещё над линией частиц. Допуск на панелях и в воздухе. */
    private static final double HALF_WIDTH_OFFSET = 0.3D;
    /** На сколько за тик полёта расширяется допуск (до половины ширины игрока). */
    private static final double AIR_WIDEN_PER_TICK = 0.02D;
    /** Сколько шагов после тонкой опоры ещё действует поблажка (прыжки с панели на панель). */
    private static final int THIN_FOOTING_MEMORY = 30;

    public MovementAccuracyChecker(@NonNull List<Waypoint> waypoints, @NonNull DirectionChecker directionChecker) {
        this(waypoints, directionChecker, 1.0D);
    }

    public MovementAccuracyChecker(@NonNull List<Waypoint> waypoints, @NonNull DirectionChecker directionChecker, double difficultyMultiplier) {
        this.waypoints = waypoints;
        this.directionChecker = directionChecker;

        double difficulty = Double.isNaN(difficultyMultiplier) || Double.isInfinite(difficultyMultiplier)
            ? 1.0D : Math.max(1.0D, difficultyMultiplier);
        this.difficultyMultiplier = difficulty;

        double extra = difficulty - 1.0D;
        this.allowedOffset = MAX_ALLOW_OFFSET / (1.0D + CORRIDOR_TIGHTEN_PER_LEVEL * extra);
        this.deviationPenalty = 1.0D + PENALTY_GROW_PER_LEVEL * extra;

        this.reset();
    }

    public double getDifficultyMultiplier() {
        return this.difficultyMultiplier;
    }

    public void onPlayerLocationChange(@NonNull Location newLocation) {
        this.onPlayerLocationChange(newLocation, true);
    }

    /**
     * ТОЧНОСТЬ - ЭТО НАСКОЛЬКО РОВНО ИГРОК ИДЁТ ПО ПУТИ В ШИРИНУ.
     * <ul>
     *   <li>Высота не судится вовсе: и расстояние до пути, и вес шага считаются только
     *   по горизонтали. Падение на слизь и отскок вверх ничего не прибавляют и не
     *   отнимают, считается только то, куда игрок ушёл вбок.</li>
     *   <li>Вес шага - пройденное по горизонтали расстояние, а не тик. Стоял, крутил
     *   головой или долго висел в воздухе над одним местом - это не шаги.</li>
     *   <li>В воздухе допуск понемногу расширяется до половины ширины игрока: в
     *   прыжке путь далеко под ногами, и точнее, чем «тело над частицами», не попасть.</li>
     * </ul>
     */
    public void onPlayerLocationChange(@NonNull Location newLocation, boolean onGround) {
        if (this.currentSegment >= this.waypoints.size() - 1) {
            return;
        }
        // Частые точки пути игрок может пройти за один шаг: перескакиваем все пройденные.
        while (this.currentSegment < this.waypoints.size() - 2
            && this.directionChecker.isCorrectDirection(this.waypoints.get(this.currentSegment + 1).getLocation(), newLocation)) {
            this.currentSegment++;
        }

        if (onGround) {
            this.airSteps = 0;
        } else if (this.airSteps < 1000) {
            this.airSteps++;
        }

        double step;
        if (!this.hasLast) {
            step = 0.0D;
        } else {
            double dx = newLocation.getX() - this.lastX, dz = newLocation.getZ() - this.lastZ;
            step = Math.sqrt(dx * dx + dz * dz);
        }
        this.hasLast = true;
        this.lastX = newLocation.getX();
        this.lastZ = newLocation.getZ();
        // На месте (поворот головы, падение строго вниз) шага нет. Рывок дальше трёх
        // блоков за раз - это телепорт, а не ходьба.
        if (step < 1.0E-4D || step > 3.0D) return;
        step = Math.min(step, 1.0D);

        // Расстояние до самого пути по горизонтали: ближайший из соседних отрезков,
        // ровно как нарисованы частицы.
        double distanceToPath = this.distanceToPath(newLocation);

        double allowed = this.allowedOffset;
        if (this.isOnThinFooting(newLocation)) {
            this.thinFootingSteps = THIN_FOOTING_MEMORY;
        } else if (this.thinFootingSteps > 0) {
            this.thinFootingSteps--;
        }
        // На панели или решётке ширина опоры 2 пикселя: удержаться на ней уже и есть
        // точная ходьба. Хитбокс игрока шире опоры, поэтому центр может быть сбоку от
        // линии, хотя ноги стоят ровно на панели.
        if (this.thinFootingSteps > 0) allowed = Math.max(allowed, HALF_WIDTH_OFFSET);
        if (this.airSteps > 0) {
            allowed = Math.max(allowed, Math.min(HALF_WIDTH_OFFSET, this.allowedOffset + AIR_WIDEN_PER_TICK * this.airSteps));
        }

        if (distanceToPath > allowed) {
            this.totalOffset += (distanceToPath - allowed) * step;
        }
        this.totalSteps += step;

        double averageDeviation = this.totalOffset / this.totalSteps;

        this.accuracy = 1.0 / (1.0 + averageDeviation * this.deviationPenalty);
    }

    /**
     * Перемотать указатель сегмента на позицию игрока, НЕ трогая накопленную точность.
     * <p>
     * Нужно после отката на чекпоинт. {@code currentSegment} умеет только расти, и без
     * перемотки игрок, вернувшийся назад, мерился бы против сегмента, который остался
     * далеко впереди: отклонение получалось огромным, и одна смерть выжигала точность
     * всего забега в ноль.
     */
    public void rewindTo(@NonNull Location location) {
        int segment = 0;
        while (segment < this.waypoints.size() - 2) {
            if (!this.directionChecker.isCorrectDirection(
                this.waypoints.get(segment + 1).getLocation(), location)) break;
            segment++;
        }
        this.currentSegment = segment;
    }

    /**
     * Слепок точности движения на момент взятия чекпоинта.
     */
    public record Snapshot(double accuracy, int currentSegment, double totalSteps, double totalOffset) {
    }

    @NonNull
    public Snapshot snapshot() {
        return new Snapshot(this.accuracy, this.currentSegment, this.totalSteps, this.totalOffset);
    }

    public void restore(@NonNull Snapshot snapshot) {
        this.accuracy = snapshot.accuracy();
        this.currentSegment = snapshot.currentSegment();
        this.totalSteps = snapshot.totalSteps();
        this.totalOffset = snapshot.totalOffset();
        this.hasLast = false;
        this.thinFootingSteps = 0;
        this.airSteps = 0;
    }

    public void reset() {
        this.accuracy = 1;
        this.currentSegment = 0;
        this.totalSteps = 0;
        this.totalOffset = 0;
        this.hasLast = false;
        this.thinFootingSteps = 0;
        this.airSteps = 0;
    }

    /** Ближайший из отрезков рядом с текущим (по горизонтали, как и раньше). */
    private double distanceToPath(@NonNull Location point) {
        int last = this.waypoints.size() - 2;
        int from = Math.max(0, this.currentSegment - 3);
        int to = Math.min(last, this.currentSegment + 2);
        double best = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            Location a = this.waypoints.get(i).getLocation();
            Location b = this.waypoints.get(i + 1).getLocation();
            best = Math.min(best, distanceToSegment(point, a, b));
        }
        return best == Double.MAX_VALUE ? 0.0D : best;
    }

    private static double distanceToSegment(@NonNull Location point, @NonNull Location a, @NonNull Location b) {
        double abx = b.getX() - a.getX(), abz = b.getZ() - a.getZ();
        double apx = point.getX() - a.getX(), apz = point.getZ() - a.getZ();
        double len = abx * abx + abz * abz;
        // Концы отрезка продлены на полблока: проскочить угол чуть дальше - это не уход вбок.
        double ext = len < 1.0E-9 ? 0.0D : 0.5D / Math.sqrt(len);
        double t = len < 1.0E-9 ? 0.0D : Math.max(-ext, Math.min(1.0D + ext, (apx * abx + apz * abz) / len));
        double dx = apx - abx * t, dz = apz - abz * t;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Стоит ли игрок на тонкой опоре: стеклянная панель, решётка, цепь. */
    private boolean isOnThinFooting(@NonNull Location at) {
        org.bukkit.World world = at.getWorld();
        if (world == null) return false;
        int y = (int) Math.floor(at.getY() - 0.05D);
        for (int i = 0; i < 4; i++) {
            double x = at.getX() + ((i & 1) == 0 ? -0.3D : 0.3D);
            double z = at.getZ() + ((i & 2) == 0 ? -0.3D : 0.3D);
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
            if (isThin(world.getBlockAt(bx, y, bz).getType())) return true;
        }
        return false;
    }

    private static boolean isThin(@NonNull org.bukkit.Material type) {
        String name = type.name();
        return name.endsWith("_PANE") || type == org.bukkit.Material.IRON_BARS || name.equals("CHAIN");
    }

    /**
     * Calculates the distance from a point to a line defined by two other points.
     *
     * @param point      the location of the point
     * @param linePoint1 the first location defining the line
     * @param linePoint2 the second location defining the line
     * @return the distance from the point to the line
     */
    private double calculateDistanceToLine(@NonNull Location point, @NonNull Location linePoint1, @NonNull Location linePoint2) {
        Vector lineVector = linePoint2.toVector().subtract(linePoint1.toVector());
        Vector pointVector = point.toVector().subtract(linePoint1.toVector());

        lineVector.setY(0);
        pointVector.setY(0);

        double dotProduct = lineVector.dot(pointVector);
        Vector projection = lineVector.multiply(dotProduct / lineVector.lengthSquared());

        Vector perpendicular = pointVector.subtract(projection);

        return perpendicular.length();
    }
}
