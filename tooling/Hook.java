import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * KitsuTube's own changes to the code of an apk: it gets to hear what plays.
 *
 *     java -cp dexlib2... Hook.java in.apk outFolder
 *
 * 1. MediaSession.setPlaybackState and setMetadata go through cat.kitsune.tube.Watch.
 * 2. The player's streaming model (VideoStreamingData in 21.35.448) tells Watch
 *    which video it is built for.
 * 3. Typeface.create goes through cat.kitsune.tube.Skin, which puts the chosen font in.
 * 4. Paint.setColor and GradientDrawable.setColor go through Skin too, for the
 *    colours that do not come from resources.
 * 5. StaticLayout.Builder.obtain goes through cat.kitsune.tube.Badges, which puts a
 *    badge after the names it knows.
 * 6. The player's own network stack (Platypus) asks java.net.ProxySelector for a proxy
 *    only when a flag is on, which is not so for every account; the flag is forced on,
 *    so the route the user chose reaches the video too.
 * 7. Cronet requests bound to a network (bindToNetwork) skip the proxy and go out directly,
 *    where the video request of a signed-in account goes; the network handle is
 *    forced to "none", so every request follows the route the user chose.
 * 8. The rectangles the player's time bar draws go through cat.kitsune.tube.Wave.
 * 9. A caption style, once made, goes to cat.kitsune.tube.Subtitles.
 * 10. The circle of the list avatars is made by cat.kitsune.tube.Shapes.
 * 11. Dialog.show goes through cat.kitsune.tube.Ui, for the plugins.
 * 12. Cronet's builder is told whether it may use QUIC (Watch.quic): not while ByeDPI is on.
 * Only the dex files that changed are written.
 */
public final class Hook {

    private static final String WATCH = "Lcat/kitsune/tube/Watch;";
    private static final String SESSION = "Landroid/media/session/MediaSession;";
    private static final String MODEL = "Lakab;";
    private static final String RESPONSE = "Lbfjn;", DETAILS = "Lbfjr;";

    private static final String TYPEFACE = "Landroid/graphics/Typeface;", SKIN = "Lcat/kitsune/tube/Skin;";

    private static final String RESOLVER =
            "Lcom/google/android/libraries/youtube/media/player/exo2/platypus/AndroidProxySettingResolver;";

    private static final String LAYER =
            "Lcom/google/android/libraries/multiplatform/elements/paintunit/PaintUnitLayer;";

    private static int layers, circles, quics;
    private static int states, metadata, models, fonts, paints, layouts, texts, widths, resolvers, bound, systems, waves, styles, shapes, dialogs, borings;

    public static void main(String[] args) throws Exception {
        File out = new File(args[1]);
        try (ZipFile apk = new ZipFile(args[0])) {
            for (Enumeration<? extends ZipEntry> all = apk.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                if (!entry.getName().matches("classes\\d*\\.dex")) continue;
                DexBackedDexFile dex = new DexBackedDexFile(Opcodes.getDefault(),
                        apk.getInputStream(entry).readAllBytes());
                if (!touches(dex)) continue;
                DexFile changed = rewriter().getDexFileRewriter().rewrite(dex);
                DexPool.writeTo(new FileDataStore(new File(out, entry.getName())), changed);
                System.out.println(entry.getName() + " rewritten");
            }
        }
        if (states == 0 || metadata == 0 || models == 0 || layouts == 0 || resolvers != 1 || bound < 4 || systems != 1 || waves == 0 || styles != 2 || shapes < 3 || dialogs == 0 || layers < 5 || quics == 0) {
            throw new IllegalStateException("hooks did not apply: " + states + ", " + metadata + ", " + models
                    + ", quic " + quics + ", resolver " + resolvers + ", bound " + bound + ", wave " + waves + ", captions " + styles + ", avatar shapes " + shapes);
        }
        System.out.println("hooks: playback state " + states + ", metadata " + metadata + ", model " + models
                + ", font " + fonts + ", colour " + paints + ", text " + layouts + "+" + texts + "+" + widths
                + ", proxy flag " + resolvers + ", unbound " + bound + ", system proxy " + systems + ", wave " + waves + ", captions " + styles + ", avatar shapes " + shapes + ", dialogs " + dialogs + ", layer outlines " + layers + ", circle calls " + circles + ", quic " + quics + ", one-line layouts " + borings);
    }

    /** The Watch method that stands in for this call, or null. */
    private static String standIn(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                && instruction.getOpcode() != Opcode.INVOKE_VIRTUAL_RANGE) return null;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        if (!call.getDefiningClass().equals(SESSION)) return null;
        if (call.getName().equals("setPlaybackState")) return "state";
        if (call.getName().equals("setMetadata")) return "metadata";
        return null;
    }

    /** Typeface.create(...), which Skin has a static twin of with the same parameters. */
    private static MethodReference font(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_STATIC
                && instruction.getOpcode() != Opcode.INVOKE_STATIC_RANGE) return null;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        if (!call.getDefiningClass().equals(TYPEFACE) || !call.getName().equals("create")) return null;
        String first = call.getParameterTypes().get(0).toString();
        return first.equals(TYPEFACE) || first.equals("Ljava/lang/String;") ? call : null;
    }

    /** The setColor(int) calls that paint something: the class they are made on, or null. */
    private static String paint(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                && instruction.getOpcode() != Opcode.INVOKE_VIRTUAL_RANGE) return null;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        if (!call.getName().equals("setColor") || call.getParameterTypes().size() != 1
                || !call.getParameterTypes().get(0).toString().equals("I")) return null;
        String on = call.getDefiningClass();
        if (on.equals("Landroid/graphics/Paint;") || on.equals("Landroid/text/TextPaint;")) {
            return "Landroid/graphics/Paint;";
        }
        return on.equals("Landroid/graphics/drawable/GradientDrawable;") ? on : null;
    }

    /** StaticLayout.Builder.obtain(text, start, end, paint, width): the call Badges stands in for. */
    private static boolean layout(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_STATIC
                && instruction.getOpcode() != Opcode.INVOKE_STATIC_RANGE) return false;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        return call.getDefiningClass().equals("Landroid/text/StaticLayout$Builder;")
                && call.getName().equals("obtain") && call.getParameterTypes().size() == 5;
    }

    /** TextView.setText(CharSequence): Badges.setText adds a badge after a name it knows. */
    private static boolean setText(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL) return false;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        return call.getDefiningClass().equals("Landroid/widget/TextView;") && call.getName().equals("setText")
                && call.getParameterTypes().size() == 1
                && call.getParameterTypes().get(0).toString().equals("Ljava/lang/CharSequence;");
    }

    /** BoringLayout.isBoring in one of the shapes Badges has a twin of. */
    private static boolean boring(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_STATIC
                && instruction.getOpcode() != Opcode.INVOKE_STATIC_RANGE) return false;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        if (!call.getDefiningClass().equals("Landroid/text/BoringLayout;")
                || !call.getName().equals("isBoring")) return false;
        String takes = String.join("", call.getParameterTypes());
        String two = "Ljava/lang/CharSequence;Landroid/text/TextPaint;", into = "Landroid/text/BoringLayout$Metrics;";
        return takes.equals(two) || takes.equals(two + into)
                || takes.equals(two + "Landroid/text/TextDirectionHeuristic;Z" + into);
    }

    /** Layout.getDesiredWidth / StaticLayout.getDesiredWidth: the width a text needs, which must include its badge. */
    private static boolean width(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_STATIC
                && instruction.getOpcode() != Opcode.INVOKE_STATIC_RANGE) return false;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        return (call.getDefiningClass().equals("Landroid/text/Layout;")
                || call.getDefiningClass().equals("Landroid/text/StaticLayout;"))
                && call.getName().equals("getDesiredWidth") && call.getReturnType().equals("F");
    }

    /** The image drawable of the lists (xnr in 21.35.448): the methods that make its circle. */
    private static boolean isAvatarImage(Method method) {
        return method.getDefiningClass().equals("Lxnr;") && method.getImplementation() != null
                && (method.getName().equals("a") || method.getName().equals("d") || method.getName().equals("draw"));
    }

    /** Those calls go to Shapes; the clip also says whose it is, so a turning shape can ask for the next frame. */
    private static Method reshaped(Method method) {
        MutableMethodImplementation changed = new MutableMethodImplementation(method.getImplementation());
        int self = method.getImplementation().getRegisterCount() - 2;
        int at = 0;
        for (Instruction instruction : method.getImplementation().getInstructions()) {
            int here = at++;
            if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL) continue;
            Instruction35c c = (Instruction35c) instruction;
            MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
            String on = call.getDefiningClass(), name = call.getName();
            boolean path = on.equals("Landroid/graphics/Path;")
                    && (name.equals("addCircle") || name.equals("addRoundRect") && call.getParameterTypes().size() == 4);
            boolean circle = on.equals("Landroid/graphics/Canvas;") && name.equals("drawCircle");
            boolean clip = on.equals("Landroid/graphics/Canvas;") && name.equals("clipPath")
                    && method.getName().equals("draw");
            if (!path && !circle && !clip) continue;
            List<CharSequence> takes = new java.util.ArrayList<>();
            takes.add(on);
            takes.addAll(call.getParameterTypes());
            if (clip) takes.add("Landroid/graphics/drawable/Drawable;");
            ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Shapes;", name, takes,
                    call.getReturnType());
            changed.replaceInstruction(here, clip
                    ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, c.getRegisterC(), c.getRegisterD(), self,
                            0, 0, ours)
                    : new BuilderInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(), c.getRegisterC(),
                            c.getRegisterD(), c.getRegisterE(), c.getRegisterF(), c.getRegisterG(), ours));
            shapes++;
        }
        return with(method, changed);
    }

    /** dialog.show(): Ui shows it and tells the plugins. */
    private static boolean dialog(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                && instruction.getOpcode() != Opcode.INVOKE_VIRTUAL_RANGE) return false;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        return call.getName().equals("show") && call.getReturnType().equals("V") && call.getParameterTypes().isEmpty()
                && (call.getDefiningClass().equals("Landroid/app/Dialog;")
                || call.getDefiningClass().equals("Landroid/app/AlertDialog;"));
    }

    /** The clipped layer of the newer renderer: the method that makes its outline, and its drawing. */
    private static boolean isLayer(Method method) {
        return method.getDefiningClass().equals(LAYER) && method.getImplementation() != null
                && (method.getName().equals("b") && method.getParameterTypes().isEmpty()
                || method.getName().equals("c"));
    }

    /** Its outline and clip calls go to Shapes, with the same registers. */
    private static Method outlined(Method method) {
        MutableMethodImplementation changed = new MutableMethodImplementation(method.getImplementation());
        int at = 0;
        for (Instruction instruction : method.getImplementation().getInstructions()) {
            int here = at++;
            Opcode code = instruction.getOpcode();
            boolean virtual = code == Opcode.INVOKE_VIRTUAL || code == Opcode.INVOKE_VIRTUAL_RANGE;
            if (!virtual && code != Opcode.INVOKE_STATIC && code != Opcode.INVOKE_STATIC_RANGE) continue;
            MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
            String on = call.getDefiningClass(), name = call.getName();
            List<String> takes = new java.util.ArrayList<>();
            for (CharSequence type : call.getParameterTypes()) takes.add(type.toString());
            if (virtual) takes.add(0, on);
            String ours = null;
            if (virtual && on.equals("Landroid/graphics/Outline;") && name.equals("setConvexPath")) {
                ours = "setPath";
            } else if (virtual && on.equals("Landroid/graphics/Outline;") && name.equals("setRoundRect")
                    && takes.size() == 6) {
                ours = "setRoundRect";
            } else if (virtual && on.equals("Landroid/graphics/Canvas;") && name.equals("clipPath")) {
                ours = "clipPath";
            } else if (!virtual && takes.equals(Arrays.asList("Landroid/graphics/Outline;",
                    "Landroid/graphics/Path;"))) {
                ours = "setPath";
            } else if (!virtual && takes.equals(Arrays.asList("Landroid/graphics/RenderNode;",
                    "Landroid/graphics/Outline;"))) {
                ours = "setOutline";
            }
            if (ours == null) continue;
            ImmutableMethodReference to = new ImmutableMethodReference("Lcat/kitsune/tube/Shapes;", ours, takes,
                    call.getReturnType());
            if (instruction instanceof Instruction35c) {
                Instruction35c c = (Instruction35c) instruction;
                changed.replaceInstruction(here, new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                        c.getRegisterCount(), c.getRegisterC(), c.getRegisterD(), c.getRegisterE(),
                        c.getRegisterF(), c.getRegisterG(), to));
            } else {
                Instruction3rc r = (Instruction3rc) instruction;
                changed.replaceInstruction(here, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                        r.getStartRegister(), r.getRegisterCount(), to));
            }
            layers++;
        }
        return with(method, changed);
    }

    /** A call that may cut something round: what Circles has in its place, or null. */
    private static String round(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                && instruction.getOpcode() != Opcode.INVOKE_VIRTUAL_RANGE) return null;
        MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
        String on = call.getDefiningClass(), name = call.getName();
        StringBuilder takes = new StringBuilder();
        for (CharSequence type : call.getParameterTypes()) takes.append(type);
        String all = name + "(" + takes + ")";
        if (on.equals("Landroid/graphics/Canvas;")) {
            switch (all) {
                case "clipPath(Landroid/graphics/Path;)":
                case "drawPath(Landroid/graphics/Path;Landroid/graphics/Paint;)":
                case "drawCircle(FFFLandroid/graphics/Paint;)":
                case "drawRoundRect(Landroid/graphics/RectF;FFLandroid/graphics/Paint;)":
                case "drawRoundRect(FFFFFFLandroid/graphics/Paint;)":
                case "drawOval(Landroid/graphics/RectF;Landroid/graphics/Paint;)":
                    return name;
                default:
                    return null;
            }
        }
        if (on.equals("Landroid/graphics/Outline;")) {
            switch (all) {
                case "setOval(IIII)":
                case "setOval(Landroid/graphics/Rect;)":
                case "setRoundRect(IIIIF)":
                case "setRoundRect(Landroid/graphics/Rect;F)":
                case "setPath(Landroid/graphics/Path;)":
                case "setConvexPath(Landroid/graphics/Path;)":
                    return name;
                default:
                    return null;
            }
        }
        return null;
    }

    /** Those calls, in any method, go to Circles with the same registers. */
    private static Method rounded(Method method) {
        MethodImplementation body = method.getImplementation();
        if (body == null) return method;
        MutableMethodImplementation changed = null;
        int at = 0;
        for (Instruction instruction : body.getInstructions()) {
            int here = at++;
            String name = round(instruction);
            if (name == null) continue;
            if (changed == null) changed = new MutableMethodImplementation(body);
            MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
            List<CharSequence> takes = new java.util.ArrayList<>();
            takes.add(call.getDefiningClass());
            takes.addAll(call.getParameterTypes());
            ImmutableMethodReference to = new ImmutableMethodReference("Lcat/kitsune/tube/Circles;", name, takes,
                    call.getReturnType());
            if (instruction instanceof Instruction35c) {
                Instruction35c c = (Instruction35c) instruction;
                changed.replaceInstruction(here, new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                        c.getRegisterCount(), c.getRegisterC(), c.getRegisterD(), c.getRegisterE(),
                        c.getRegisterF(), c.getRegisterG(), to));
            } else {
                Instruction3rc r = (Instruction3rc) instruction;
                changed.replaceInstruction(here, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                        r.getStartRegister(), r.getRegisterCount(), to));
            }
            circles++;
        }
        return changed == null ? method : with(method, changed);
    }

    private static boolean isModel(Method method) {
        if (!method.getDefiningClass().equals(MODEL) || !method.getName().equals("<init>")) return false;
        List<? extends CharSequence> takes = method.getParameterTypes();
        if (takes.size() == 1) return takes.get(0).toString().equals(RESPONSE);
        return takes.size() == 2 && takes.get(1).toString().equals(DETAILS);
    }

    /** AndroidProxySettingResolver.a(Intent, MediaFetchController, ConnectivityManager, boolean). */
    private static boolean isResolver(Method method) {
        if (!method.getDefiningClass().equals(RESOLVER) || !method.getName().equals("a")) return false;
        List<? extends CharSequence> takes = method.getParameterTypes();
        return takes.size() == 4 && takes.get(3).toString().equals("Z") && method.getImplementation() != null;
    }

    /** A method that takes a network handle (a long last) and binds a request or an engine to it. */
    private static boolean isBinding(Method method) {
        MethodImplementation body = method.getImplementation();
        if (body == null) return false;
        List<? extends CharSequence> takes = method.getParameterTypes();
        if (takes.isEmpty() || !takes.get(takes.size() - 1).toString().equals("J")) return false;
        if (method.getName().equals("bindToNetwork")) return true;
        for (Instruction instruction : body.getInstructions()) {
            if (!(instruction instanceof ReferenceInstruction)) continue;
            Object ref = ((ReferenceInstruction) instruction).getReference();
            if (ref instanceof MethodReference && ((MethodReference) ref).getName().equals("bindToNetwork")) return true;
        }
        return false;
    }

    /** The handle is -1, the one that means no network in particular. */
    private static Method unbind(Method method) {
        MethodImplementation body = method.getImplementation();
        int register = body.getRegisterCount() - 2;
        MutableMethodImplementation changed = new MutableMethodImplementation(body);
        changed.addInstruction(0, new BuilderInstruction21s(Opcode.CONST_WIDE_16, register, -1));
        bound++;
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(), changed);
    }

    /** enableQuic(boolean) of a Cronet engine builder: the name is Cronet's own and is kept. */
    private static boolean isQuic(Method method) {
        return method.getName().equals("enableQuic") && method.getImplementation() != null
                && method.getParameterTypes().size() == 1 && method.getParameterTypes().get(0).toString().equals("Z");
    }

    /** What it was given goes through Watch first. */
    private static Method quic(Method method) {
        MethodImplementation body = method.getImplementation();
        int register = body.getRegisterCount() - 1;
        ImmutableMethodReference to = new ImmutableMethodReference(WATCH, "quic", Arrays.asList("Z"), "Z");
        MutableMethodImplementation changed = new MutableMethodImplementation(body);
        changed.addInstruction(0, new BuilderInstruction11x(Opcode.MOVE_RESULT, register));
        changed.addInstruction(0, register < 16
                ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0, to)
                : new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, register, 1, to));
        quics++;
        return with(method, changed);
    }

    /** Chromium's reading of the system proxy: bvdg.a(ProxyInfo). */
    private static boolean isSystemProxy(Method method) {
        List<? extends CharSequence> takes = method.getParameterTypes();
        return method.getDefiningClass().equals("Lbvdg;") && method.getName().equals("a")
                && takes.size() == 1 && takes.get(0).toString().equals("Landroid/net/ProxyInfo;")
                && method.getImplementation() != null;
    }

    /** The proxy it is given is first passed through KitsuTube. */
    private static Method systemProxy(Method method) {
        MethodImplementation body = method.getImplementation();
        int register = body.getRegisterCount() - 1;
        ImmutableMethodReference to = new ImmutableMethodReference(WATCH, "proxy",
                Arrays.asList("Landroid/net/ProxyInfo;"), "Landroid/net/ProxyInfo;");
        MutableMethodImplementation changed = new MutableMethodImplementation(body);
        changed.addInstruction(0, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, register));
        changed.addInstruction(0, register < 16
                ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0, to)
                : new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, register, 1, to));
        systems++;
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(), changed);
    }

    /** The last parameter, the flag, is true whatever was passed. */
    private static Method forceProxy(Method method) {
        MethodImplementation body = method.getImplementation();
        int register = body.getRegisterCount() - 1;
        MutableMethodImplementation changed = new MutableMethodImplementation(body);
        changed.addInstruction(0, register < 16
                ? new BuilderInstruction11n(Opcode.CONST_4, register, 1)
                : new BuilderInstruction21s(Opcode.CONST_16, register, 1));
        resolvers++;
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(), changed);
    }

    /** The player's time bar (jla in 21.35.448) drawing itself. */
    private static boolean isTimeBar(Method method) {
        // jla is the bar. Each of its pieces (the whole of it, or one chapter) is drawn by one of
        // jlf, jlg, jlh and jli, and those lean on pkr: cJ the gradient of the played part, cK, cL
        // and cM the pieces of a bar with chapters
        String type = method.getDefiningClass(), name = method.getName();
        boolean bar = type.equals("Ljla;") && name.equals("onDraw");
        boolean helper = type.equals("Lpkr;") && name.matches("c[JKLM]");
        boolean piece = type.matches("Ljl[fghi];") && name.equals("b") && method.getParameterTypes().size() == 1;
        return (bar || helper || piece) && method.getImplementation() != null;
    }

    /** Its rectangles are drawn by Wave: the same registers, the canvas becoming an argument. */
    private static Method waved(Method method) {
        MutableMethodImplementation changed = new MutableMethodImplementation(method.getImplementation());
        int at = 0;
        for (Instruction instruction : method.getImplementation().getInstructions()) {
            int here = at++;
            if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                    && instruction.getOpcode() != Opcode.INVOKE_VIRTUAL_RANGE) continue;
            MethodReference call = (MethodReference) ((ReferenceInstruction) instruction).getReference();
            // in the bar itself, the knob and the last restore() are where the wave is put down
            boolean after = method.getDefiningClass().equals("Ljla;")
                    && call.getDefiningClass().equals("Landroid/graphics/Canvas;")
                    && (call.getName().equals("drawCircle") || call.getName().equals("restore"));
            boolean gradient = call.getDefiningClass().equals("Latrv;") && call.getName().equals("draw");
            if (!gradient && !after && (!call.getDefiningClass().equals("Landroid/graphics/Canvas;")
                    || !(call.getName().equals("drawRect") || call.getName().equals("drawRoundRect")))) continue;
            List<CharSequence> takes = new java.util.ArrayList<>();
            takes.add(gradient ? "Landroid/graphics/drawable/Drawable;" : "Landroid/graphics/Canvas;");
            takes.addAll(call.getParameterTypes());
            ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Wave;",
                    call.getName(), takes, "V");
            if (instruction instanceof Instruction35c) {
                Instruction35c c = (Instruction35c) instruction;
                changed.replaceInstruction(here, new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                        c.getRegisterCount(), c.getRegisterC(), c.getRegisterD(), c.getRegisterE(),
                        c.getRegisterF(), c.getRegisterG(), ours));
            } else {
                Instruction3rc r = (Instruction3rc) instruction;
                changed.replaceInstruction(here, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                        r.getStartRegister(), r.getRegisterCount(), ours));
            }
            waves++;
        }
        return with(method, changed);
    }

    /** A constructor of the caption style (arkf in 21.35.448). */
    private static boolean isCaptionStyle(Method method) {
        return method.getDefiningClass().equals("Larkf;") && method.getName().equals("<init>")
                && method.getImplementation() != null;
    }

    /** Before it returns, the finished object is shown to Subtitles. */
    private static Method restyled(Method method) {
        MutableMethodImplementation changed = new MutableMethodImplementation(method.getImplementation());
        int object = -1, at = 0;
        java.util.ArrayList<Integer> returns = new java.util.ArrayList<>();
        for (Instruction instruction : method.getImplementation().getInstructions()) {
            if (instruction.getOpcode() == Opcode.IPUT) object = ((Instruction22c) instruction).getRegisterB();
            if (instruction.getOpcode() == Opcode.RETURN_VOID) returns.add(at);
            at++;
        }
        if (object < 0 || returns.size() != 1) throw new IllegalStateException("caption style is not as expected");
        ImmutableMethodReference to = new ImmutableMethodReference("Lcat/kitsune/tube/Subtitles;", "styled",
                Arrays.asList("Ljava/lang/Object;"), "V");
        // the call takes the place of the return, so jumps to the return still pass through it
        changed.replaceInstruction(returns.get(0), new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,
                object, 1, to));
        changed.addInstruction(returns.get(0) + 1, new BuilderInstruction10x(Opcode.RETURN_VOID));
        styles++;
        return with(method, changed);
    }

    private static Method with(Method method, MethodImplementation body) {
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(), body);
    }

    private static boolean touches(DexBackedDexFile dex) {
        for (ClassDef type : dex.getClasses()) {
            for (Method method : type.getMethods()) {
                if (isModel(method) || isResolver(method) || isBinding(method) || isSystemProxy(method)
                        || isTimeBar(method) || isCaptionStyle(method) || isAvatarImage(method) || isLayer(method)
                        || isQuic(method)) return true;
                if (method.getImplementation() == null) continue;
                for (Instruction instruction : method.getImplementation().getInstructions()) {
                    if (standIn(instruction) != null || font(instruction) != null || paint(instruction) != null
                            || layout(instruction) || setText(instruction)
                            || width(instruction) || boring(instruction) || dialog(instruction)
                            || round(instruction) != null) return true;
                }
            }
        }
        return false;
    }

    private static Method announce(Method method) {
        MethodImplementation body = method.getImplementation();
        boolean whole = method.getParameterTypes().size() == 1;
        // the last register holds the last parameter: the response, or the details
        int register = body.getRegisterCount() - 1;
        ImmutableMethodReference to = new ImmutableMethodReference(WATCH, whole ? "response" : "video",
                Arrays.asList("Ljava/lang/Object;"), "V");
        MutableMethodImplementation changed = new MutableMethodImplementation(body);
        changed.addInstruction(0, register < 16
                ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0, to)
                : new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, register, 1, to));
        models++;
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(), changed);
    }

    private static DexRewriter rewriter() {
        return new DexRewriter(new RewriterModule() {
            @Override
            public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                Rewriter<Instruction> usual = super.getInstructionRewriter(rewriters);
                return instruction -> {
                    if (layout(instruction)) {
                        layouts++;
                        MethodReference old = (MethodReference) ((ReferenceInstruction) instruction).getReference();
                        ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Badges;",
                                "obtain", old.getParameterTypes(), old.getReturnType());
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    if (boring(instruction)) {
                        borings++;
                        MethodReference old = (MethodReference) ((ReferenceInstruction) instruction).getReference();
                        ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Badges;",
                                "isBoring", old.getParameterTypes(), old.getReturnType());
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    if (width(instruction)) {
                        widths++;
                        MethodReference old = (MethodReference) ((ReferenceInstruction) instruction).getReference();
                        ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Badges;",
                                "getDesiredWidth", old.getParameterTypes(), "F");
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    if (dialog(instruction)) {
                        dialogs++;
                        ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Ui;",
                                "show", Arrays.asList("Landroid/app/Dialog;"), "V");
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    if (setText(instruction)) {
                        texts++;
                        Instruction35c c = (Instruction35c) instruction;
                        ImmutableMethodReference ours = new ImmutableMethodReference("Lcat/kitsune/tube/Badges;",
                                "setText", Arrays.asList("Landroid/widget/TextView;", "Ljava/lang/CharSequence;"), "V");
                        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                c.getRegisterG(), ours);
                    }
                    String painted = paint(instruction);
                    if (painted != null) {
                        paints++;
                        ImmutableMethodReference ours = new ImmutableMethodReference(SKIN, "setColor",
                                Arrays.asList(painted, "I"), "V");
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    MethodReference create = font(instruction);
                    if (create != null) {
                        fonts++;
                        ImmutableMethodReference ours = new ImmutableMethodReference(SKIN, "create",
                                create.getParameterTypes(), TYPEFACE);
                        if (instruction instanceof Instruction35c) {
                            Instruction35c c = (Instruction35c) instruction;
                            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                    c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                    c.getRegisterG(), ours);
                        }
                        Instruction3rc r = (Instruction3rc) instruction;
                        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                                r.getRegisterCount(), ours);
                    }
                    String name = standIn(instruction);
                    if (name == null) return usual.rewrite(instruction);
                    ImmutableMethodReference to = new ImmutableMethodReference(WATCH, name, Arrays.asList(SESSION,
                            name.equals("state") ? "Landroid/media/session/PlaybackState;"
                                    : "Landroid/media/MediaMetadata;"), "V");
                    if (name.equals("state")) states++;
                    else metadata++;
                    // the same registers in the same order: the session simply becomes an argument
                    if (instruction instanceof Instruction35c) {
                        Instruction35c c = (Instruction35c) instruction;
                        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, c.getRegisterCount(),
                                c.getRegisterC(), c.getRegisterD(), c.getRegisterE(), c.getRegisterF(),
                                c.getRegisterG(), to);
                    }
                    Instruction3rc r = (Instruction3rc) instruction;
                    return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(),
                            r.getRegisterCount(), to);
                };
            }

            @Override
            public Rewriter<Method> getMethodRewriter(Rewriters rewriters) {
                Rewriter<Method> usual = super.getMethodRewriter(rewriters);
                Rewriter<Method> special = method -> isModel(method) ? announce(usual.rewrite(method))
                        : isResolver(method) ? forceProxy(usual.rewrite(method))
                        : isBinding(method) ? unbind(usual.rewrite(method))
                        : isSystemProxy(method) ? systemProxy(usual.rewrite(method))
                        : isTimeBar(method) ? waved(usual.rewrite(method))
                        : isCaptionStyle(method) ? restyled(usual.rewrite(method))
                        : isAvatarImage(method) ? reshaped(usual.rewrite(method))
                        : isLayer(method) ? outlined(usual.rewrite(method))
                        : isQuic(method) ? quic(usual.rewrite(method)) : usual.rewrite(method);
                // last, so that the hooks above find their own calls as they were
                return method -> rounded(special.rewrite(method));
            }
        });
    }
}
