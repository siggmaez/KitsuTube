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
 *     java -cp ARSCLib.jar Layer.java in.apk outFolder values.txt newPackage settings.xml-path...
 *
 * values.txt holds lines "type name kind number", kind being dp or ref.
 * Only the files that changed are written, under their names in the apk.
 */
public final class Layer {

    private static final int THEME = 0x01010000, LABEL = 0x01010001, NAME = 0x01010003,
            EXPORTED = 0x01010010, AUTHORITIES = 0x01010018, MIME_TYPE = 0x01010026,
            TARGET_PACKAGE = 0x01010021, TARGET_CLASS = 0x0101002f, TITLE = 0x010101e1,
            KEY = 0x010101e8, FOREGROUND_TYPE = 0x01010599,
            PERMISSION = 0x01010006, TARGET_ACTIVITY = 0x01010202, BACKUP_AGENT = 0x0101027f,
            VALUE = 0x01010024;

    private static File out;

    public static void main(String[] args) throws Exception {
        out = new File(args[1]);
        try (ZipFile apk = new ZipFile(args[0])) {
            AndroidManifestBlock manifest = AndroidManifestBlock.load(open(apk, "AndroidManifest.xml"));
            String old = manifest.getPackageName();
            String own = args[3];
            rename(manifest.getManifestElement(), old, own);
            manifest.setPackageName(own);
            declare(manifest, own);
            microg(manifest);
            manifest.setMinSdkVersion(31);
            manifest.refreshFull();
            save("AndroidManifest.xml", manifest.getBytes());

            TableBlock table = TableBlock.load(open(apk, "resources.arsc"));
            restyle(table, Files.readAllLines(new File(args[2]).toPath()));
            table.refreshFull();
            save("resources.arsc", table.getBytes());

            int rows = 0;
            for (int i = 4; i < args.length; i++) {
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
     * Another package, so that it installs beside YouTube: class names are made full
     * first, then everything two apps may not both declare gets the new name.
     */
    private static void rename(ResXmlElement element, String old, String own) {
        String tag = element.getName();
        for (ResXmlAttribute attribute : attributes(element)) {
            int id = attribute.getNameId();
            if (attribute.getValueType() != ValueType.STRING) continue;
            String value = attribute.getValueAsString();
            if (value == null) continue;
            boolean isClass = id == NAME && (tag.equals("activity") || tag.equals("service")
                    || tag.equals("receiver") || tag.equals("provider") || tag.equals("application")
                    || tag.equals("activity-alias")) || id == TARGET_ACTIVITY || id == BACKUP_AGENT;
            if (isClass) {
                if (value.startsWith(".")) attribute.setValueAsString(old + value);
                else if (value.indexOf('.') < 0) attribute.setValueAsString(old + "." + value);
                continue;
            }
            if (id == AUTHORITIES) {
                attribute.setValueAsString(value.startsWith(old) ? own + value.substring(old.length())
                        : own + "." + value);
            } else if (value.startsWith("com.google.android.c2dm") || value.startsWith(
                    "com.google.android.providers.gsf.permission")) {
                attribute.setValueAsString("app.revanced" + value.substring("com.google".length()));
            } else if (value.startsWith(old + ".") && (tag.equals("permission") || tag.equals("uses-permission")
                    || id == PERMISSION || tag.equals("permission-group"))) {
                attribute.setValueAsString(own + value.substring(old.length()));
            }
        }
        Iterator<ResXmlElement> children = element.getElements();
        while (children.hasNext()) rename(children.next(), old, own);
    }

    private static List<ResXmlAttribute> attributes(ResXmlElement element) {
        List<ResXmlAttribute> all = new ArrayList<>();
        Iterator<ResXmlAttribute> each = element.getAttributes();
        while (each.hasNext()) all.add(each.next());
        return all;
    }

    /** MicroG answers for the app as if it were Google's own YouTube. */
    private static void microg(AndroidManifestBlock manifest) {
        ResXmlElement app = manifest.getApplicationElement();
        String[][] data = {
                {"app.revanced.android.gms.SPOOFED_PACKAGE_NAME", "com.google.android.youtube"},
                {"app.revanced.android.gms.SPOOFED_PACKAGE_SIGNATURE", "24bb24c05e47e0aefa68a58a766179d9b613a600"}};
        for (String[] pair : data) {
            ResXmlElement meta = app.newElement("meta-data");
            text(meta, "name", NAME, pair[0]);
            text(meta, "value", VALUE, pair[1]);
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
        ResXmlElement download = activity(app, "cat.kitsune.tube.DownloadActivity", 0x0103000f);
        ResXmlElement filter = download.newElement("intent-filter");
        text(filter.newElement("action"), "name", NAME, "android.intent.action.SEND");
        text(filter.newElement("category"), "name", NAME, "android.intent.category.DEFAULT");
        text(filter.newElement("data"), "mimeType", MIME_TYPE, "text/plain");

        ResXmlElement service = app.newElement("service");
        text(service, "name", NAME, "cat.kitsune.tube.DownloadService");
        value(service, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        value(service, "foregroundServiceType", FOREGROUND_TYPE, ValueType.HEX, 1);
    }

    private static ResXmlElement activity(ResXmlElement app, String name, int theme) {
        ResXmlElement activity = app.newElement("activity");
        value(activity, "theme", THEME, ValueType.REFERENCE, theme);
        text(activity, "label", LABEL, "KitsuTube");
        text(activity, "name", NAME, name);
        value(activity, "exported", EXPORTED, ValueType.BOOLEAN, 0);
        return activity;
    }

    /** A "KitsuTube" row at the top of the settings screen. */
    private static boolean addRow(ResXmlElement screen, String own) {
        Iterator<ResXmlElement> children = screen.getElements();
        if (!children.hasNext()) return false;
        ResXmlElement row = screen.newElementAt(0, "Preference");
        text(row, "title", TITLE, "KitsuTube");
        text(row, "key", KEY, "kitsutube_settings_root");
        ResXmlElement intent = row.newElement("intent");
        text(intent, "targetPackage", TARGET_PACKAGE, own);
        text(intent, "targetClass", TARGET_CLASS, "cat.kitsune.tube.SettingsActivity");
        return true;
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
