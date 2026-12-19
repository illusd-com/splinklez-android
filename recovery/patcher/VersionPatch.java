import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * The 1.1.0 bytecode has its own version inlined by kotlinc (BuildConfig.VERSION_NAME / VERSION_CODE are
 * compile-time constants): "1.1.0" in strings (UA header, 設定 › 版本, update banner) and the int 10 in the
 * update check. Rewrites them to the version being built, in place, so the jar matches app/build.gradle.kts.
 *
 * usage: VersionPatch in.jar out.jar versionName versionCode
 */
public class VersionPatch {
    static final String OLD_NAME = "1.1.0";
    static final int OLD_CODE = 10;
    static final java.util.regex.Pattern BRAND = java.util.regex.Pattern.compile("communityeom|communeon", java.util.regex.Pattern.CASE_INSENSITIVE);
    // Methods whose literal 10 is the app's own versionCode (checked: the only int 10s in them),
    // plus any 10 compared with getMinSupportedVersionCode() (AppRootKt.Shell). 4 in total.
    static final Map<String, String> CODE_METHODS = Map.of(
        "cc/huhm/splinklez/ui/AppViewModel$checkUpdate$1", "invokeSuspend",
        "cc/huhm/splinklez/ui/AppViewModel", "checkUpdateNow");

    /** `10 < update.getMinSupportedVersionCode()` anywhere (the forced-update dialog in AppRootKt.Shell). */
    static boolean comparesWithMinSupported(AbstractInsnNode n) {
        AbstractInsnNode x = n.getNext();
        for (int k = 0; k < 3 && x != null; k++, x = x.getNext()) {
            if (x instanceof MethodInsnNode m && m.name.equals("getMinSupportedVersionCode")) return true;
        }
        return false;
    }

    /**
     * 1.2.3: the recovered 防災 LazyColumn hides the typhoon section when there is no storm. Insert
     * `AlertsExtrasKt.typhoonEmpty(LazyColumn)` right before the block that follows the typhoon blocks
     * (the one built from composableLambdaInstance(-299545250, ...)), so an explicit empty state can show there.
     */
    static final String HOOK_CLASS = "cc/huhm/splinklez/ui/AlertsScreenKt";
    static final String HOOK_METHOD = "AlertsScreen$lambda$24$0$0";
    static final int HOOK_KEY = -299545250;
    static final String SCOPE = "Landroidx/compose/foundation/lazy/LazyListScope;";


    static final String TREND_CLASS = "cc/huhm/splinklez/ui/WeatherDetailScreenKt";
    static final String TREND_DESC = "(Lcc/huhm/splinklez/ui/Detail;Landroidx/compose/runtime/Composer;I)V";
    /** SpzTrend takes Any so it can compile against the file-private recovered Detail class. */
    static final String TREND_HOOK_DESC = "(Ljava/lang/Object;Landroidx/compose/runtime/Composer;I)V";

    /** Replace the recovered Trend body with SpzWeatherKt.SpzTrend (spaced labels, no overlap). */
    static int hookTrend(MethodNode m) {
        if (!"Trend".equals(m.name) || !TREND_DESC.equals(m.desc)) return 0;
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, 0));
        add.add(new VarInsnNode(Opcodes.ALOAD, 1));
        add.add(new VarInsnNode(Opcodes.ILOAD, 2));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/ui/SpzWeatherKt", "SpzTrend", TREND_HOOK_DESC, false));
        add.add(new InsnNode(Opcodes.RETURN));
        m.instructions.insert(add);
        return 1;
    }

    static int hookAlerts(MethodNode m) {
        Type[] args = Type.getArgumentTypes(m.desc);
        int slot = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1, scope = -1;
        for (Type t : args) { if (t.getDescriptor().equals(SCOPE)) scope = slot; slot += t.getSize(); }
        if (scope < 0) throw new IllegalStateException("hook: no LazyListScope parameter in " + m.name);
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n instanceof LdcInsnNode l && l.cst instanceof Integer k && k == HOOK_KEY) {
                AbstractInsnNode x = n.getPrevious();
                while (x != null && !(x instanceof VarInsnNode v && v.getOpcode() == Opcodes.ALOAD && v.var == scope)) x = x.getPrevious();
                if (x == null) throw new IllegalStateException("hook: no ALOAD scope before key");
                InsnList add = new InsnList();
                add.add(new VarInsnNode(Opcodes.ALOAD, scope));
                add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/extras/AlertsExtrasKt", "typhoonEmpty", "(" + SCOPE + ")V", false));
                m.instructions.insertBefore(x, add);
                return 1;
            }
        }
        return 0;
    }


    static final String TICKER_CLASS = "cc/huhm/splinklez/ui/MastheadKt";
    static final String TICKER_DESC = "(Lcc/huhm/splinklez/data/Market;Landroidx/compose/ui/Modifier;ZLandroidx/compose/runtime/Composer;II)V";
    static final String TICKER_HOOK = "(Lcc/huhm/splinklez/data/Market;Landroidx/compose/ui/Modifier;ZLandroidx/compose/runtime/Composer;I)V";

    static int hookTicker(MethodNode m) {
        if (!"Ticker".equals(m.name) || !TICKER_DESC.equals(m.desc)) return 0;
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, 0));
        add.add(new VarInsnNode(Opcodes.ALOAD, 1));
        add.add(new VarInsnNode(Opcodes.ILOAD, 2));
        add.add(new VarInsnNode(Opcodes.ALOAD, 3));
        add.add(new VarInsnNode(Opcodes.ILOAD, 4));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzTicker", TICKER_HOOK, false));
        add.add(new InsnNode(Opcodes.RETURN));
        m.instructions.insert(add);
        return 1;
    }

    /** Call immediately after startRestartGroup. Only safe for hooks that emit no Compose nodes. */
    static int insertAfterRestart(MethodNode m, InsnList add) {
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n instanceof MethodInsnNode inv && "startRestartGroup".equals(inv.name)) {
                m.instructions.insert(n, add);
                return 1;
            }
        }
        return 0;
    }

    /** First real instruction after {@code n} (skips labels, frames, line numbers). */
    static AbstractInsnNode nextCode(AbstractInsnNode n) {
        for (n = n.getNext(); n != null; n = n.getNext()) {
            if (n.getOpcode() >= 0) return n;
        }
        return null;
    }

    /** Local that holds the Composer after startRestartGroup, else the original Composer argument. */
    static int composerLocal(MethodNode m) {
        Type[] args = Type.getArgumentTypes(m.desc);
        int slot = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1, orig = -1;
        for (Type t : args) {
            if (t.getDescriptor().equals("Landroidx/compose/runtime/Composer;")) orig = slot;
            slot += t.getSize();
        }
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n instanceof MethodInsnNode inv && "startRestartGroup".equals(inv.name)) {
                AbstractInsnNode s = nextCode(n);
                if (s instanceof VarInsnNode v && v.getOpcode() == Opcodes.ASTORE) return v.var;
                break;
            }
        }
        return orig;
    }

    /**
     * Insert at the start of the real composable body: after {@code shouldExecute} says run,
     * and after {@code startDefaults}/{@code endDefaults} if present.
     * Emitting nodes before that, or when the group is about to {@code skipToGroupEnd},
     * crashes with "No nodes can be emitted before calling skipAndEndGroup"
     * (1.5.1/1.5.2 NewsPanel; 1.5.9 WeatherPanel on Samsung SDK 37).
     */
    static int insertAtComposableBody(MethodNode m, InsnList add) {
        AbstractInsnNode start = null;
        for (AbstractInsnNode n : m.instructions.toArray()) {
            if (n instanceof MethodInsnNode inv && "startRestartGroup".equals(inv.name)) {
                start = n;
                break;
            }
        }
        if (start == null) return 0;
        AbstractInsnNode should = null;
        for (AbstractInsnNode n = start.getNext(); n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode inv && "shouldExecute".equals(inv.name)) {
                should = n;
                break;
            }
        }
        if (should == null) return 0;
        AbstractInsnNode j = nextCode(should);
        while (j != null) {
            int op = j.getOpcode();
            if (op >= Opcodes.ISTORE && op <= Opcodes.ASTORE) { j = nextCode(j); continue; }
            if (op >= Opcodes.ILOAD && op <= Opcodes.ALOAD) { j = nextCode(j); continue; }
            break;
        }
        if (!(j instanceof JumpInsnNode jmp)) return 0;
        int op = jmp.getOpcode();
        AbstractInsnNode at;
        if (op == Opcodes.IFEQ) at = jmp.getNext();
        else if (op == Opcodes.IFNE) at = jmp.label;
        else return 0;

        AbstractInsnNode endDef = null;
        boolean sawStart = false;
        for (AbstractInsnNode n = at; n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode inv) {
                if ("startDefaults".equals(inv.name)) sawStart = true;
                if (sawStart && "endDefaults".equals(inv.name)) { endDef = n; break; }
            }
        }
        if (endDef != null) {
            m.instructions.insert(endDef, add);
            return 1;
        }
        if (op == Opcodes.IFEQ) m.instructions.insert(jmp, add);
        else m.instructions.insert(jmp.label, add);
        return 1;
    }

    static int hookWeatherStamp(MethodNode m) {
        if (!"WeatherPanel".equals(m.name)) return 0;
        int composer = composerLocal(m);
        if (composer < 0) throw new IllegalStateException("hook: no Composer in WeatherPanel");
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, 0));
        add.add(new VarInsnNode(Opcodes.ALOAD, 1));
        add.add(new VarInsnNode(Opcodes.ALOAD, composer));
        add.add(new InsnNode(Opcodes.ICONST_0));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzWeatherStamp",
            "(Ljava/lang/String;Lcc/huhm/splinklez/data/WeatherState;Landroidx/compose/runtime/Composer;I)V", false));
        return insertAtComposableBody(m, add);
    }

    static int hookChatBind(MethodNode m) {
        if (!"ChatScreen".equals(m.name)) return 0;
        // Non-composable: ChatScreen has a startDefaults region with skipToGroupEnd.
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, 1));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzChatBind",
            "(Lcc/huhm/splinklez/ui/ChatViewModel;)V", false));
        return insertAfterRestart(m, add);
    }

    static int hookMessageFail(MethodNode m) {
        if (!"MessageBlock".equals(m.name)) return 0;
        int composer = composerLocal(m);
        if (composer < 0) throw new IllegalStateException("hook: no Composer in MessageBlock");
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1));
        add.add(new VarInsnNode(Opcodes.ALOAD, composer));
        add.add(new InsnNode(Opcodes.ICONST_0));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzMessageFail",
            "(Lcc/huhm/splinklez/ui/Bubble;Landroidx/compose/runtime/Composer;I)V", false));
        return insertAtComposableBody(m, add);
    }

    static int hookNewsLive(MethodNode m) {
        if (!"NewsPanel".equals(m.name)) return 0;
        int composer = composerLocal(m);
        if (composer < 0) throw new IllegalStateException("hook: no Composer in NewsPanel");
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, composer));
        add.add(new InsnNode(Opcodes.ICONST_0));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzNewsLive",
            "(Landroidx/compose/runtime/Composer;I)V", false));
        return insertAtComposableBody(m, add);
    }

    static int hookVmFail(MethodNode m) {
        if (!"VmLine".equals(m.name)) return 0;
        int composer = composerLocal(m);
        if (composer < 0) throw new IllegalStateException("hook: no Composer in VmLine");
        InsnList add = new InsnList();
        add.add(new VarInsnNode(Opcodes.ALOAD, 0));
        add.add(new VarInsnNode(Opcodes.ALOAD, composer));
        add.add(new InsnNode(Opcodes.ICONST_0));
        add.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "cc/huhm/splinklez/polish/PolishHooksKt", "SpzVmFail",
            "(Lcc/huhm/splinklez/ui/VmRun;Landroidx/compose/runtime/Composer;I)V", false));
        return insertAtComposableBody(m, add);
    }

    public static void main(String[] a) throws Exception {
        String name = a[2]; int code = Integer.parseInt(a[3]);
        int strings = 0, ints = 0, hooks = 0, renamed = 0;
        try (ZipInputStream in = new ZipInputStream(new FileInputStream(a[0]));
             ZipOutputStream out = new ZipOutputStream(new FileOutputStream(a[1]))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                byte[] b = in.readAllBytes();
                if (e.getName().endsWith(".class")) {
                    ClassNode cn = new ClassNode();
                    new ClassReader(b).accept(cn, 0);
                    boolean changed = false;
                    for (MethodNode m : cn.methods) {
                        if (cn.name.equals(HOOK_CLASS) && m.name.equals(HOOK_METHOD)) {
                            int h = hookAlerts(m);
                            hooks += h; changed |= h > 0;
                        }
                        if (cn.name.equals(TREND_CLASS)) {
                            int h = hookTrend(m);
                            hooks += h; changed |= h > 0;
                        }
                        if (cn.name.equals(TICKER_CLASS)) {
                            int h = hookTicker(m);
                            hooks += h; changed |= h > 0;
                        }
                        if (cn.name.equals("cc/huhm/splinklez/ui/HomeScreenKt")) {
                            int h = hookWeatherStamp(m);
                            hooks += h; changed |= h > 0;
                            h = hookNewsLive(m);
                            hooks += h; changed |= h > 0;
                        }
                        if (cn.name.equals("cc/huhm/splinklez/ui/ChatScreenKt")) {
                            int h = hookChatBind(m);
                            hooks += h; changed |= h > 0;
                            h = hookMessageFail(m);
                            hooks += h; changed |= h > 0;
                        }
                        if (cn.name.equals("cc/huhm/splinklez/ui/VmUiKt")) {
                            int h = hookVmFail(m);
                            hooks += h; changed |= h > 0;
                        }
                        boolean codeHere = m.name.equals(CODE_METHODS.get(cn.name));
                        for (AbstractInsnNode n : m.instructions.toArray()) {
                            if (n instanceof LdcInsnNode l && l.cst instanceof String s && s.contains(OLD_NAME)) {
                                String t = s.replace(OLD_NAME + "（" + OLD_CODE + "）", name + "（" + code + "）").replace(OLD_NAME, name);
                                l.cst = t; strings++; changed = true;
                            }
                            // 1.6.5: rename the old community brand (Communityeom / Communeon) to Commons in recovered UI strings.
                            if (n instanceof LdcInsnNode l2 && l2.cst instanceof String s2 && BRAND.matcher(s2).find()) {
                                l2.cst = BRAND.matcher(s2).replaceAll("Commons"); renamed++; changed = true;
                            }
                            if (n instanceof IntInsnNode i && i.getOpcode() == Opcodes.BIPUSH && i.operand == OLD_CODE
                                    && (codeHere || comparesWithMinSupported(i))) {
                                m.instructions.set(i, code <= 127 ? new IntInsnNode(Opcodes.BIPUSH, code) : new IntInsnNode(Opcodes.SIPUSH, code));
                                ints++; changed = true;
                            }
                        }
                    }
                    if (changed) {
                        ClassWriter w = new ClassWriter(0);
                        cn.accept(w);
                        b = w.toByteArray();
                    }
                }
                out.putNextEntry(new ZipEntry(e.getName()));
                out.write(b);
                out.closeEntry();
            }
        }
        System.out.println("version patch -> " + name + " (" + code + "): " + strings + " strings, " + ints + " version-code literals");
        System.out.println("hooks: " + hooks);
        System.out.println("brand rename -> Commons: " + renamed + " strings");
        if (renamed != 2) throw new IllegalStateException("expected 2 recovered brand strings, got " + renamed);
        if (hooks != 8) throw new IllegalStateException("expected 8 hooks (Alerts, Trend, Ticker, Weather, NewsLive, ChatBind, MessageFail, VmFail), got " + hooks);
        if (ints != 4) throw new IllegalStateException("expected 4 version-code literals, got " + ints);
    }
}
