import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.value.EncodedValue;
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.immutable.value.ImmutableStringEncodedValue;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * KitsuTube's own changes to YouTube's code.
 *
 *     java -cp dexlib2... Patch.java in.apk outFolder newPackage microg-names.txt
 *
 * 1. Everything that addresses Google Play services addresses MicroG instead.
 * 2. The check for Play services answers that they are there.
 * microg-names.txt lists the names MicroG's manifest declares.
 * Only the dex files that changed are written.
 */
public final class Patch {

    private static final String OLD = "com.google.android.youtube";
    private static final String GMS = "app.revanced.android.gms";

    private static Set<String> microg;
    private static Set<String> own;
    private static int strings, checks, kept;

    public static void main(String[] args) throws Exception {
        File out = new File(args[1]);
        String pack = args[2];
        microg = new HashSet<>(Files.readAllLines(new File(args[3]).toPath(), StandardCharsets.UTF_8));
        own = new HashSet<>();
        for (String tail : new String[] {".SuggestionProvider", ".chime_sdk_file_provider", ".fileprovider",
                ".lifecycle-trojan", ".mlkitinitprovider", ".photopicker_images"}) {
            own.add(OLD + tail);
        }
        try (ZipFile apk = new ZipFile(args[0])) {
            for (Enumeration<? extends ZipEntry> all = apk.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                if (!entry.getName().matches("classes\\d*\\.dex")) continue;
                DexBackedDexFile dex = new DexBackedDexFile(Opcodes.getDefault(),
                        apk.getInputStream(entry).readAllBytes());
                if (!touches(dex, pack)) continue;
                DexFile changed = rewriter(pack).getDexFileRewriter().rewrite(dex);
                DexPool.writeTo(new FileDataStore(new File(out, entry.getName())), changed);
                System.out.println(entry.getName() + " rewritten");
            }
        }
        if (strings == 0 || checks == 0 || kept == 0) {
            throw new IllegalStateException("patch did not apply: strings " + strings + ", checks " + checks);
        }
        System.out.println("code: " + strings + " addresses redirected, " + checks + " service checks answered");
    }

    /** The address to use instead, or null to leave the string as it is. */
    private static String replacement(String text, String pack) {
        if (text.equals(OLD)) return itself;
        if (text.equals("com.google.android.gms")) return GMS;
        if (text.equals("com.google")) return "app.revanced"; // the account type
        if (own.contains(text)) return pack + text.substring(OLD.length());
        if (text.equals("package:" + OLD)) return "package:" + pack;
        if (text.startsWith("content://")) {
            for (String authority : new String[] {"com.google.android.gsf.gservices",
                    "com.google.android.gms.phenotype"}) {
                String at = "content://" + authority;
                if (text.startsWith(at)) {
                    return "content://" + authority.replace("com.google", "app.revanced") + text.substring(at.length());
                }
            }
            return null;
        }
        if (text.startsWith("com.google.android.gms") || text.startsWith("com.google.android.gsf")
                || text.startsWith("com.google.android.c2dm") || text.startsWith("com.google.iid")) {
            String theirs = "app.revanced" + text.substring("com.google".length());
            if (microg.contains(theirs)) return theirs;
        }
        return null;
    }

    private static final String GIVE_UP = "Failed to fetch kids onboarding status, finishing the App.";

    /** YouTube closes itself when this one request fails; a re-signed app must not. */
    private static boolean givesUp(Method method) {
        if (method.getImplementation() == null) return false;
        for (Instruction instruction : method.getImplementation().getInstructions()) {
            if (GIVE_UP.equals(text(instruction))) return true;
        }
        return false;
    }

    private static Method keepOpen(Method method) {
        MethodImplementation body = method.getImplementation();
        List<Instruction> code = new ArrayList<>();
        for (Instruction instruction : body.getInstructions()) {
            if (instruction instanceof ReferenceInstruction && ((ReferenceInstruction) instruction).getReference()
                    .toString().endsWith(";->finishAffinity()V")) {
                // as long as what it replaces, so that every jump still lands
                for (int i = 0; i < instruction.getCodeUnits(); i++) {
                    code.add(new com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x(Opcode.NOP));
                }
                kept++;
            } else {
                code.add(instruction);
            }
        }
        return new com.android.tools.smali.dexlib2.immutable.ImmutableMethod(method.getDefiningClass(),
                method.getName(), method.getParameters(), method.getReturnType(), method.getAccessFlags(),
                method.getAnnotations(), method.getHiddenApiRestrictions(), new ImmutableMethodImplementation(
                        body.getRegisterCount(), code, body.getTryBlocks(), body.getDebugItems()));
    }

    private static String itself;

    /**
     * Whether the method uses YouTube's package name to mean the running app: it builds
     * a component of its own, or it is the list of Google's apps that the start-up
     * checker lets through. Elsewhere the name goes to servers and stays.
     */
    private static boolean namesItself(Method method) {
        MethodImplementation body = method.getImplementation();
        if (body == null) return false;
        boolean name = false, component = false, list = false;
        for (Instruction instruction : body.getInstructions()) {
            String said = text(instruction);
            if (OLD.equals(said)) name = true;
            if ("com.google.android.apps.youtube.creator".equals(said)) list = true;
            if (instruction instanceof ReferenceInstruction && ((ReferenceInstruction) instruction).getReference()
                    .toString().startsWith("Landroid/content/ComponentName;-><init>(Ljava/lang/String;")) {
                component = true;
            }
        }
        return name && (component || list);
    }

    private static String text(Instruction instruction) {
        if (instruction.getOpcode() != Opcode.CONST_STRING
                && instruction.getOpcode() != Opcode.CONST_STRING_JUMBO) return null;
        return ((StringReference) ((ReferenceInstruction) instruction).getReference()).getString();
    }

    /** GooglePlayServicesUtil's static "is it available" methods, known by what they say. */
    private static Set<String> serviceChecks(ClassDef type) {
        Set<String> found = new HashSet<>();
        boolean util = false;
        for (Method method : type.getMethods()) {
            MethodImplementation body = method.getImplementation();
            if (body == null) continue;
            for (Instruction instruction : body.getInstructions()) {
                String said = text(instruction);
                if (said != null && said.equals("GooglePlayServicesUtil")) util = true;
            }
        }
        if (!util) return found;
        for (Method method : type.getMethods()) {
            List<String> in = new ArrayList<>();
            for (CharSequence p : method.getParameterTypes()) in.add(p.toString());
            boolean asks = !in.isEmpty() && in.get(0).equals("Landroid/content/Context;")
                    && (in.size() == 1 || in.size() == 2 && in.get(1).equals("I"));
            if (asks && method.getReturnType().equals("I") && (method.getAccessFlags() & 0x8) != 0) {
                found.add(method.getName() + String.join("", in));
            }
        }
        return found;
    }

    private static boolean touches(DexBackedDexFile dex, String pack) {
        for (ClassDef type : dex.getClasses()) {
            if (!serviceChecks(type).isEmpty()) return true;
            for (Method method : type.getMethods()) {
                if (method.getImplementation() == null) continue;
                for (Instruction instruction : method.getImplementation().getInstructions()) {
                    String said = text(instruction);
                    if (said != null && (said.equals(GIVE_UP) || replacement(said, pack) != null || said.equals(OLD))) return true;
                }
            }
        }
        return false;
    }

    private static DexRewriter rewriter(String pack) {
        return new DexRewriter(new RewriterModule() {
            @Override
            public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                Rewriter<Instruction> usual = super.getInstructionRewriter(rewriters);
                return instruction -> {
                    String said = text(instruction);
                    String instead = said == null ? null : replacement(said, pack);
                    if (instead == null) return usual.rewrite(instruction);
                    strings++;
                    int register = ((OneRegisterInstruction) instruction).getRegisterA();
                    ImmutableStringReference to = new ImmutableStringReference(instead);
                    return instruction.getOpcode() == Opcode.CONST_STRING
                            ? new ImmutableInstruction21c(Opcode.CONST_STRING, register, to)
                            : new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, register, to);
                };
            }

            @Override
            public Rewriter<Method> getMethodRewriter(Rewriters rewriters) {
                Rewriter<Method> usual = super.getMethodRewriter(rewriters);
                return method -> {
                    if (givesUp(method)) return keepOpen(usual.rewrite(method));
                    if (!namesItself(method)) return usual.rewrite(method);
                    itself = pack;
                    try {
                        Method done = usual.rewrite(method);
                        // the rewriter is lazy: walk the code while the mark is up
                        MethodImplementation body = done.getImplementation();
                        List<Instruction> code = new ArrayList<>();
                        for (Instruction instruction : body.getInstructions()) code.add(instruction);
                        return new com.android.tools.smali.dexlib2.immutable.ImmutableMethod(done.getDefiningClass(),
                                done.getName(), done.getParameters(), done.getReturnType(), done.getAccessFlags(),
                                done.getAnnotations(), done.getHiddenApiRestrictions(),
                                new ImmutableMethodImplementation(body.getRegisterCount(), code,
                                        body.getTryBlocks(), body.getDebugItems()));
                    } finally {
                        itself = null;
                    }
                };
            }

            @Override
            public Rewriter<EncodedValue> getEncodedValueRewriter(Rewriters rewriters) {
                Rewriter<EncodedValue> usual = super.getEncodedValueRewriter(rewriters);
                return value -> {
                    if (value instanceof StringEncodedValue) {
                        String instead = replacement(((StringEncodedValue) value).getValue(), pack);
                        // constants kept in fields, where an exact "com.google" may mean something else
                        if (instead != null && !instead.equals("app.revanced")) {
                            return new ImmutableStringEncodedValue(instead);
                        }
                    }
                    return usual.rewrite(value);
                };
            }

            @Override
            public Rewriter<ClassDef> getClassDefRewriter(Rewriters rewriters) {
                Rewriter<ClassDef> usual = super.getClassDefRewriter(rewriters);
                return type -> {
                    Set<String> answer = serviceChecks(type);
                    ClassDef done = usual.rewrite(type);
                    return answer.isEmpty() ? done : new Answered(done, answer);
                };
            }
        });
    }

    /** A class in which the named methods only say "success". */
    private static final class Answered extends com.android.tools.smali.dexlib2.base.reference.BaseTypeReference
            implements ClassDef {
        private final ClassDef was;
        private final Set<String> names;

        Answered(ClassDef was, Set<String> names) {
            this.was = was;
            this.names = names;
        }

        private List<Method> fix(Iterable<? extends Method> methods) {
            List<Method> out = new ArrayList<>();
            for (Method m : methods) {
                StringBuilder key = new StringBuilder(m.getName());
                for (CharSequence p : m.getParameterTypes()) key.append(p);
                if (!names.contains(key.toString()) || !m.getReturnType().equals("I")) {
                    out.add(m);
                    continue;
                }
                checks++;
                MethodImplementation body = new ImmutableMethodImplementation(
                        m.getImplementation().getRegisterCount(),
                        List.of(new ImmutableInstruction11n(Opcode.CONST_4, 0, 0),
                                new ImmutableInstruction11x(Opcode.RETURN, 0)),
                        Collections.emptyList(), Collections.emptyList());
                out.add(new com.android.tools.smali.dexlib2.immutable.ImmutableMethod(m.getDefiningClass(),
                        m.getName(), m.getParameters(), m.getReturnType(), m.getAccessFlags(), m.getAnnotations(),
                        m.getHiddenApiRestrictions(), body));
            }
            return out;
        }

        @Override public String getType() { return was.getType(); }
        @Override public int getAccessFlags() { return was.getAccessFlags(); }
        @Override public String getSuperclass() { return was.getSuperclass(); }
        @Override public List<String> getInterfaces() { return new ArrayList<>(was.getInterfaces()); }
        @Override public String getSourceFile() { return was.getSourceFile(); }
        @Override public Set<? extends com.android.tools.smali.dexlib2.iface.Annotation> getAnnotations() {
            return was.getAnnotations();
        }
        @Override public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getStaticFields() {
            return was.getStaticFields();
        }
        @Override public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getInstanceFields() {
            return was.getInstanceFields();
        }
        @Override public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getFields() {
            return was.getFields();
        }
        @Override public Iterable<? extends Method> getDirectMethods() { return fix(was.getDirectMethods()); }
        @Override public Iterable<? extends Method> getVirtualMethods() { return fix(was.getVirtualMethods()); }
        @Override public Iterable<? extends Method> getMethods() {
            List<Method> all = new ArrayList<>(fix(was.getDirectMethods()));
            all.addAll(fix(was.getVirtualMethods()));
            return all;
        }
    }
}
