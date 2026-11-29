import javassist.*;
import javassist.expr.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Правки ядра Paper 1.16.5 (сборка 794) для паркур-сервера ParkourBeat.
 * Берёт patched_1.16.5.jar, меняет несколько классов и пишет новый jar.
 * Каждая правка проверяет, что нашла ровно то, что ожидала, иначе сборка падает.
 */
public class CorePatcher {
    static final String P = "net.minecraft.server.v1_16_R3.";
    static final Map<String, byte[]> changed = new LinkedHashMap<>();
    static final List<String> report = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        String in = args[0], out = args[1];
        ClassPool pool = new ClassPool(true);
        pool.insertClassPath(in);

        // 1. Мобы без ИИ: ветка "не в сознании" всегда (цели, поиск пути, мозг не тикают).
        {
            CtClass c = pool.get(P + "EntityInsentient");
            CtMethod m = c.getDeclaredMethod("doTick");
            int[] n = {0};
            m.instrument(new ExprEditor() {
                public void edit(FieldAccess f) throws CannotCompileException {
                    if (f.isReader() && f.getFieldName().equals("aware")) { f.replace("$_ = false;"); n[0]++; }
                }
            });
            expect("EntityInsentient.doTick: aware", n[0], 1);
            save(c);
        }

        // 2. Тик чанков: без естественного спавна, без подсчёта мобов каждый тик,
        //    без молний/снега/льда и случайных тиков блоков (уровни не тают, не гниют, не растут).
        {
            CtClass c = pool.get(P + "ChunkProviderServer");
            CtMethod tick = c.getDeclaredMethod("tickChunks");
            int[] n = new int[4];
            tick.instrument(new ExprEditor() {
                public void edit(FieldAccess f) throws CannotCompileException {
                    if (f.isReader() && f.getFieldName().equals("affectsSpawning")) { f.replace("$_ = false;"); n[0]++; }
                }
                public void edit(MethodCall mc) throws CannotCompileException {
                    String cls = mc.getClassName(), name = mc.getMethodName();
                    if (cls.endsWith("PlayerMobDistanceMap") && name.equals("update")) { mc.replace("{}"); n[1]++; }
                    else if (cls.equals(P + "SpawnerCreature") && name.equals("countMobs")) {
                        mc.replace("$_ = $proceed($1, java.util.Collections.emptyList(), $3, $4);"); n[2]++;
                    }
                    else if (cls.equals(P + "WorldServer") && name.equals("doMobSpawning")) { mc.replace("{}"); n[3]++; }
                }
            });
            expect("tickChunks: affectsSpawning", n[0], 1);
            expect("tickChunks: playerMobDistanceMap.update", n[1], 1);
            expect("tickChunks: countMobs", n[2], 2);
            expect("tickChunks: doMobSpawning", n[3], 1);

            CtMethod lambda = null;
            for (CtMethod m : c.getDeclaredMethods()) if (m.getName().startsWith("lambda$tickChunks$")) lambda = m;
            if (lambda == null) throw new IllegalStateException("нет lambda$tickChunks$");
            int[] k = new int[2];
            lambda.instrument(new ExprEditor() {
                public void edit(MethodCall mc) throws CannotCompileException {
                    try {
                        String cls = mc.getClassName(), name = mc.getMethodName(), sig = mc.getSignature();
                        if (cls.equals(P + "SpawnerCreature") && name.equals("a") && sig.startsWith("(L" + P.replace('.', '/') + "WorldServer;L" + P.replace('.', '/') + "Chunk;")) {
                            mc.replace("{}"); k[0]++;
                        } else if (cls.equals(P + "WorldServer") && name.equals("a") && sig.equals("(L" + P.replace('.', '/') + "Chunk;I)V")) {
                            mc.replace("{}"); k[1]++;
                        }
                    } catch (Exception e) { throw new CannotCompileException(e); }
                }
            });
            expect("tickChunks lambda: SpawnerCreature.a", k[0], 1);
            expect("tickChunks lambda: WorldServer.a(Chunk,int)", k[1], 1);
            save(c);
        }

        // 3. Блоки-спавнеры только для красоты: не спавнят и не тикают.
        {
            CtClass c = pool.get(P + "MobSpawnerAbstract");
            CtMethod m = c.getMethod("c", "()V");
            m.setBody("{}");
            report.add("MobSpawnerAbstract.c: выключен");
            save(c);
        }

        write(in, out);
        report.forEach(System.out::println);
    }

    static void expect(String what, int got, int want) {
        if (got != want) throw new IllegalStateException(what + ": найдено " + got + ", ожидалось " + want);
        report.add(what + ": ок (" + got + ")");
    }

    static void save(CtClass c) throws Exception {
        // Карты кадров стека пересобираются: без них JVM не примет изменённые методы.
        javassist.bytecode.ClassFile cf = c.getClassFile();
        for (Object o : cf.getMethods()) {
            javassist.bytecode.MethodInfo mi = (javassist.bytecode.MethodInfo) o;
            if (mi.getCodeAttribute() != null) mi.rebuildStackMapIf6(c.getClassPool(), cf);
        }
        changed.put(c.getName().replace('.', '/') + ".class", c.toBytecode());
        c.defrost();
    }

    static void write(String in, String out) throws IOException {
        try (ZipInputStream zin = new ZipInputStream(new BufferedInputStream(new FileInputStream(in)));
             ZipOutputStream zout = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            ZipEntry e;
            Set<String> done = new HashSet<>();
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (!done.add(name)) continue;
                // Подписи Mojang/Paper больше не сходятся с изменёнными классами.
                if (name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA"))) continue;
                ZipEntry ne = new ZipEntry(name);
                ne.setTime(e.getTime());
                zout.putNextEntry(ne);
                byte[] data = changed.containsKey(name) ? changed.get(name) : zin.readAllBytes();
                zout.write(data);
                zout.closeEntry();
            }
        }
    }
}
