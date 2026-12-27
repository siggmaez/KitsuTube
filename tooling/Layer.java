import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ValueType;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The changes KitsuTube makes to the manifest and the resources of an apk.
 *
 *     java -cp ARSCLib.jar Layer.java in.apk outFolder values.txt settings.xml-path...
 *
 * values.txt holds lines "type name kind number", kind being dp or ref.
 * Only the files that changed are written, under their names in the apk.
 */
public final class Layer {

    private static final int THEME = 0x01010000, LABEL = 0x01010001, NAME = 0x01010003,
            EXPORTED = 0x01010010, AUTHORITIES = 0x01010018, MIME_TYPE = 0x01010026,
            TARGET_PACKAGE = 0x01010021, TARGET_CLASS = 0x0101002f, TITLE = 0x010101e1,
            KEY = 0x010101e8, FOREGROUND_TYPE = 0x01010599,
            ICON = 0x01010002, ROUND_ICON = 0x0101052c, RESOURCE = 0x01010025, PROCESS = 0x01010011,
            LAUNCH_MODE = 0x0101001d, TASK_AFFINITY = 0x01010012, NO_RECENTS = 0x01010017,
            PERMISSION = 0x01010006, VALUE = 0x01010024, EXTRACT_NATIVE = 0x010104ea,
            SCHEME = 0x01010027, HOST = 0x01010028, PATH_PATTERN = 0x0101002c;

    private static File out;

    public static void main(String[] args) throws Exception {
        out = new File(args[1]);
        try (ZipFile apk = new ZipFile(args[0])) {
            AndroidManifestBlock manifest = AndroidManifestBlock.load(open(apk, "AndroidManifest.xml"));
            String own = manifest.getPackageName();
            declare(manifest, own);
            manifest.setMinSdkVersion(31);
            manifest.refreshFull();
            save("AndroidManifest.xml", manifest.getBytes());

            TableBlock table = TableBlock.load(open(apk, "resources.arsc"));
            restyle(table, Files.readAllLines(new File(args[2]).toPath()));
            ResXmlElement application = manifest.getApplicationElement();
            int icon = application.searchAttributeByResourceId(ICON).getData();
            icon(table);
            int[] others = others(apk, table);
            // the base patches' own settings row, under a name that says what it is
            for (Entry entry : find(table, "string", "morphe_settings_title")) {
                if (!entry.isNull()) entry.setValueAsString("Настройки мода");
            }
            text(application, "label", LABEL, "KitsuTube");
            value(application, "icon", ICON, ValueType.REFERENCE, icon);
            value(application, "roundIcon", ROUND_ICON, ValueType.REFERENCE, icon);
            launcher(manifest, icon, others);
            manifest.refreshFull();
            save("AndroidManifest.xml", manifest.getBytes());
            table.refreshFull();
            save("resources.arsc", table.getBytes());

            int rows = 0;
            for (int i = 3; i < args.length; i++) {
                ResXmlDocument screen = new ResXmlDocument();
                screen.readBytes(new com.reandroid.arsc.io.BlockReader(open(apk, args[i])));
                if (addRow(screen.getDocumentElement(), own)) {
                    screen.refreshFull();
                    save(args[i], screen.getBytes());
                    rows++;
                }
            }
            if (rows == 0) throw new IllegalStateException("no settings screen took the KitsuTube row");
            System.out.println("package " + own);
        }
    }

    /**
     * KitsuTube's icon in place of the drawables the launcher icon is made of.
     */
    private static void icon(TableBlock table) {
        String[][] layers = {
                {"mipmap", "adaptiveproduct_youtube_2024_q4_background_color_108", "background"},
                {"mipmap", "adaptiveproduct_youtube_2024_q4_foreground_color_108", "foreground"},
                {"drawable", "ringo2_adaptive_monochrome_ic_youtube_launcher", "foreground"}};
        for (String[] layer : layers) {
            ResourceEntry resource = find(table, layer[0], layer[1]);
            for (Entry entry : resource) {
                if (!entry.isNull()) entry.setValueAsString("res/kitsutube/" + layer[2] + ".png");
            }
        }
    }

    /** The icons one may choose instead: files in art/icons, and the name of each one's start. */
    private static final String[][] OTHERS = {{"mittens", "MittensActivity"}, {"windows", "WindowsActivity"},
            {"kitsucraft", "KitsuCraftActivity"}, {"schema", "SchemaActivity"}, {"rainbow", "RainbowActivity"},
            {"neon", "NeonActivity"}, {"vicecity", "ViceCityActivity"}, {"diamond", "DiamondActivity"},
            {"graffiti", "GraffitiActivity"}, {"newyear", "NewYearActivity"},
            {"claudetube", "ClaudeTubeActivity"}};

    /** An adaptive icon for each of them, made like YouTube's own, as new resources. */
    private static int[] others(ZipFile apk, TableBlock table) throws Exception {
        String from = null;
        for (Entry entry : find(table, "mipmap", "ringo2_ic_launcher")) {
            if (!entry.isNull()) from = entry.getResValue().getValueAsString();
        }
        PackageBlock pack = find(table, "mipmap", "ringo2_ic_launcher").getPackageBlock();
        String[] parts = {"background", "foreground", "monochrome"};
        int[] icons = new int[OTHERS.length];
        for (int i = 0; i < OTHERS.length; i++) {
            String key = OTHERS[i][0];
            ResXmlDocument icon = new ResXmlDocument();
            icon.readBytes(new com.reandroid.arsc.io.BlockReader(open(apk, from)));
            int at = 0;
            Iterator<ResXmlElement> each = icon.getDocumentElement().getElements();
            while (each.hasNext()) {
                String file = key + "_" + parts[at++];
                Entry layer = pack.getOrCreate("-nodpi", "mipmap", "kitsutube_" + file);
                layer.setValueAsString("res/kitsutube/" + file + ".png");
                each.next().searchAttributeByResourceId(0x01010199)
                        .setTypeAndData(ValueType.REFERENCE, layer.getResourceId());
            }
            if (at != 3) throw new IllegalStateException("the icon has " + at + " layers");
            icon.refreshFull();
            save("res/kitsutube/" + key + ".xml", icon.getBytes());
            Entry whole = pack.getOrCreate("-anydpi", "mipmap", "kitsutube_" + key);
            whole.setValueAsString("res/kitsutube/" + key + ".xml");
            icons[i] = whole.getResourceId();
        }
        return icons;
    }

    private static ResourceEntry find(TableBlock table, String type, String name) {
        for (PackageBlock pack : table) {
            ResourceEntry resource = table.getResource(pack, type, name);
            if (resource != null) return resource;
        }
        throw new IllegalStateException("no resource " + type + "/" + name);
    }

    /** The home screen opens StartActivity, which looks for MicroG and goes on to YouTube. */
    private static void launcher(AndroidManifestBlock manifest, int icon, int[] others) {
        ResXmlElement app = manifest.getApplicationElement();
        List<ResXmlElement> components = new ArrayList<>();
        Iterator<ResXmlElement> each = app.getElements();
        while (each.hasNext()) components.add(each.next());
        int shortcuts = 0;
        for (ResXmlElement component : components) {
            List<ResXmlElement> inside = new ArrayList<>();
            Iterator<ResXmlElement> children = component.getElements();
            while (children.hasNext()) inside.add(children.next());
            boolean was = false;
            for (ResXmlElement filter : inside) {
                if (!filter.getName().equals("intent-filter")) continue;
                List<ResXmlElement> parts = new ArrayList<>();
                Iterator<ResXmlElement> all = filter.getElements();
                while (all.hasNext()) parts.add(all.next());
                for (ResXmlElement part : parts) {
                    ResXmlAttribute name = part.searchAttributeByResourceId(NAME);
                    if (name != null && "android.intent.category.LAUNCHER".equals(name.getValueAsString())) {
                        filter.remove(part);
                        was = true;
                    }
                }
            }
            if (!was) continue;
            for (ResXmlElement meta : inside) {
                ResXmlAttribute name = meta.searchAttributeByResourceId(NAME);
                ResXmlAttribute resource = meta.searchAttributeByResourceId(RESOURCE);
                if (resource != null && name != null && "android.app.shortcuts".equals(name.getValueAsString())) {
                    shortcuts = resource.getData();
                }
            }
        }
        ResXmlElement start = activity(app, "cat.kitsune.tube.StartActivity", 0x01030237);
        value(start, "exported", EXPORTED, ValueType.BOOLEAN, -1);
        value(start, "icon", ICON, ValueType.REFERENCE, icon);
        value(start, "launchMode", LAUNCH_MODE, ValueType.DEC, 1);
        text(start, "process", PROCESS, ":setup");
        // a task of its own, so that YouTube's task begins with YouTube's activity
        text(start, "taskAffinity", TASK_AFFINITY, "");
        value(start, "excludeFromRecents", NO_RECENTS, ValueType.BOOLEAN, -1);
        ResXmlElement filter = start.newElement("intent-filter");
        text(filter.newElement("action"), "name", NAME, "android.intent.action.MAIN");
        text(filter.newElement("category"), "name", NAME, "android.intent.category.LAUNCHER");
        if (shortcuts != 0) {
            ResXmlElement meta = start.newElement("meta-data");
            text(meta, "name", NAME, "android.app.shortcuts");
            value(meta, "resource", RESOURCE, ValueType.REFERENCE, shortcuts);
        }
        // the same start under each other icon; off until it is chosen in the settings
        for (int i = 0; i < OTHERS.length; i++) {
            ResXmlElement alias = app.newElement("activity-alias");
            text(alias, "name", NAME, "cat.kitsune.tube." + OTHERS[i][1]);
            text(alias, "targetActivity", 0x01010202, "cat.kitsune.tube.StartActivity");
            value(alias, "exported", EXPORTED, ValueType.BOOLEAN, -1);
            value(alias, "enabled", 0x0101000e, ValueType.BOOLEAN, 0);
            value(alias, "icon", ICON, ValueType.REFERENCE, others[i]);
            value(alias, "roundIcon", ROUND_ICON, ValueType.REFERENCE, others[i]);
            ResXmlElement other = alias.newElement("intent-filter");
            text(other.newElement("action"), "name", NAME, "android.intent.action.MAIN");
            text(other.newElement("category"), "name", NAME, "android.intent.category.LAUNCHER");
            if (shortcuts != 0) {
                ResXmlElement meta = alias.newElement("meta-data");
                text(meta, "name", NAME, "android.app.shortcuts");
                value(meta, "resource", RESOURCE, ValueType.REFERENCE, shortcuts);
            }
        }
        ResXmlElement queries = manifest.getManifestElement().newElement("queries");
        text(queries.newElement("package"), "name", NAME, "app.revanced.android.gms");
        ResXmlElement install = manifest.getManifestElement().newElement("uses-permission");
        text(install, "name", NAME, "android.permission.REQUEST_INSTALL_PACKAGES");
    }

    private static InputStream open(ZipFile apk, String name) throws Exception {
        ZipEntry entry = apk.getEntry(name);
        try (InputStream in = apk.getInputStream(entry)) {
            return new ByteArrayInputStream(in.readAllBytes());
        }
    }

    private static void save(String name, byte[] data) throws Exception {
        File file = new File(out, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), data);
    }

    private static void text(ResXmlElement element, String name, int id, String value) {
        element.getOrCreateAndroidAttribute(name, id).setValueAsString(value);
    }

    private static void value(ResXmlElement element, String name, int id, ValueType type, int data) {
        element.getOrCreateAndroidAttribute(name, id).setTypeAndData(type, data);
    }

    private static void declare(AndroidManifestBlock manifest, String own) {
        ResXmlElement app = manifest.getApplicationElement();

        ResXmlElement provider = app.newElement("provider");
        text(provider, "name", NAME, "cat.kitsune.tube.TubeProvider");
        value(provider, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        text(provider, "authorities", AUTHORITIES, own + ".kitsutube");

        // android:Theme.DeviceDefault.DayNight and android:Theme.Translucent
        activity(app, "cat.kitsune.tube.SettingsActivity", 0x01030237);
        activity(app, "cat.kitsune.tube.LockActivity", 0x01030237);
        ResXmlElement download = activity(app, "cat.kitsune.tube.DownloadActivity", 0x0103000f);
        ResXmlElement filter = download.newElement("intent-filter");
        text(filter.newElement("action"), "name", NAME, "android.intent.action.SEND");
        text(filter.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
        text(filter.newElement("data"), "mimeType", MIME_TYPE, "text/plain");

        // the plugins' buttons in the share menu; turned on by Plugins only while there is one
        ResXmlElement share = activity(app, "cat.kitsune.tube.ShareActivity", 0x01030010);
        text(share, "label", LABEL, "Плагины KitsuTube");
        value(share, "exported", EXPORTED, ValueType.BOOLEAN, -1);
        value(share, "enabled", 0x0101000e, ValueType.BOOLEAN, 0);
        ResXmlElement shared = share.newElement("intent-filter");
        text(shared.newElement("action"), "name", NAME, "android.intent.action.SEND");
        text(shared.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
        text(shared.newElement("data"), "mimeType", MIME_TYPE, "text/plain");

        plugins(app);
        styles(app);

        ResXmlElement service = app.newElement("service");
        text(service, "name", NAME, "cat.kitsune.tube.DownloadService");
        value(service, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        value(service, "foregroundServiceType", FOREGROUND_TYPE, ValueType.HEX, 1);

        // ByeDPI: a VPN for this app alone, in a process of its own
        ResXmlElement vpn = app.newElement("service");
        text(vpn, "name", NAME, "cat.kitsune.tube.ByeDpiService");
        value(vpn, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        text(vpn, "permission", PERMISSION, "android.permission.BIND_VPN_SERVICE");
        text(vpn, "process", PROCESS, ":byedpi");
        text(vpn.newElement("intent-filter").newElement("action"), "name", NAME, "android.net.VpnService");
        ResXmlElement always = vpn.newElement("meta-data");
        text(always, "name", NAME, "android.net.VpnService.SUPPORTS_ALWAYS_ON");
        value(always, "value", VALUE, ValueType.BOOLEAN, 0);
        // ByeDPI is a program: it has to lie in the file system to be run
        value(app, "extractNativeLibs", EXTRACT_NATIVE, ValueType.BOOLEAN, -1);
    }

    /**
     * "Open with" and "share" for plugin files. A .kplugin has no type of its own: most apps call it
     * a binary file, some a zip, and those that keep the name in the address are matched by it.
     */
    private static void plugins(ResXmlElement app) {
        // android:Theme.Translucent.NoTitleBar
        ResXmlElement take = activity(app, "cat.kitsune.tube.PluginActivity", 0x01030010);
        text(take, "label", LABEL, "Загрузить плагин на KitsuTube");
        value(take, "exported", EXPORTED, ValueType.BOOLEAN, -1);
        for (String action : new String[] {"android.intent.action.VIEW", "android.intent.action.SEND"}) {
            ResXmlElement filter = take.newElement("intent-filter");
            text(filter.newElement("action"), "name", NAME, action);
            text(filter.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
            for (String type : new String[] {"application/octet-stream", "application/zip",
                    "application/x-kplugin"}) {
                text(filter.newElement("data"), "mimeType", MIME_TYPE, type);
            }
        }
        ResXmlElement named = take.newElement("intent-filter");
        text(named.newElement("action"), "name", NAME, "android.intent.action.VIEW");
        text(named.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
        ResXmlElement data = named.newElement("data");
        text(data, "scheme", SCHEME, "content");
        text(data, "host", HOST, "*");
        text(data, "mimeType", MIME_TYPE, "*/*");
        // the pattern stops at the first dot it meets, so names with dots in them need their own
        String dot = ".*\\.";
        for (int dots = 1; dots <= 4; dots++) {
            text(named.newElement("data"), "pathPattern", PATH_PATTERN, dot.repeat(dots) + "kplugin");
        }
    }

    /** The same for a style file, .kstyle: JSON inside, called a binary file or JSON by other apps. */
    private static void styles(ResXmlElement app) {
        ResXmlElement take = activity(app, "cat.kitsune.tube.StyleActivity", 0x01030010);
        text(take, "label", LABEL, "Добавить стиль в KitsuTube");
        value(take, "exported", EXPORTED, ValueType.BOOLEAN, -1);
        for (String action : new String[] {"android.intent.action.VIEW", "android.intent.action.SEND"}) {
            ResXmlElement filter = take.newElement("intent-filter");
            text(filter.newElement("action"), "name", NAME, action);
            text(filter.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
            for (String type : new String[] {"application/octet-stream", "application/json",
                    "application/x-kstyle"}) {
                text(filter.newElement("data"), "mimeType", MIME_TYPE, type);
            }
        }
        ResXmlElement named = take.newElement("intent-filter");
        text(named.newElement("action"), "name", NAME, "android.intent.action.VIEW");
        text(named.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
        ResXmlElement data = named.newElement("data");
        text(data, "scheme", SCHEME, "content");
        text(data, "host", HOST, "*");
        text(data, "mimeType", MIME_TYPE, "*/*");
        String dot = ".*\\.";
        for (int dots = 1; dots <= 4; dots++) {
            text(named.newElement("data"), "pathPattern", PATH_PATTERN, dot.repeat(dots) + "kstyle");
        }
    }

    private static ResXmlElement activity(ResXmlElement app, String name, int theme) {
        ResXmlElement activity = app.newElement("activity");
        value(activity, "theme", THEME, ValueType.REFERENCE, theme);
        text(activity, "label", LABEL, "KitsuTube");
        text(activity, "name", NAME, name);
        value(activity, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        return activity;
    }

    /** A "KitsuTube" row in the place of the row the base patches add; their notice is in "О проекте". */
    private static boolean addRow(ResXmlElement parent, String own) {
        int index = 0;
        Iterator<ResXmlElement> children = parent.getElements();
        List<ResXmlElement> seen = new ArrayList<>();
        while (children.hasNext()) seen.add(children.next());
        for (ResXmlElement child : seen) {
            ResXmlAttribute key = child.searchAttributeByResourceId(KEY);
            if (key != null && "morphe_settings_root".equals(key.getValueAsString())) {
                ResXmlElement row = parent.newElementAt(index, child.getName(true));
                text(row, "title", TITLE, "KitsuTube");
                text(row, "key", KEY, "kitsutube_settings_root");
                ResXmlElement intent = row.newElement("intent");
                text(intent, "targetPackage", TARGET_PACKAGE, own);
                text(intent, "targetClass", TARGET_CLASS, "cat.kitsune.tube.SettingsActivity");
                parent.remove(child);
                return true;
            }
            index++;
        }
        for (ResXmlElement child : seen) {
            if (addRow(child, own)) return true;
        }
        return false;
    }

    private static void restyle(TableBlock table, List<String> lines) {
        int done = 0;
        List<String> missing = new ArrayList<>();
        for (String line : lines) {
            String[] part = line.trim().split(" ");
            boolean found = false;
            for (PackageBlock pack : table) {
                ResourceEntry resource = table.getResource(pack, part[0], part[1]);
                if (resource == null) continue;
                for (Entry entry : resource) {
                    if (entry.isNull()) continue;
                    int number = (int) Long.parseLong(part[3]);
                    if (part[2].equals("dp")) entry.setValueAsRaw(ValueType.DIMENSION, (number << 8) | 1);
                    else entry.setValueAsReference(number);
                    found = true;
                }
            }
            if (found) done++;
            else missing.add(part[1]);
        }
        System.out.println("resources restyled " + done + ", not found " + missing);
    }
}
