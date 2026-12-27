/* KitsuTube (GPL-3.0). The plain-Java parts of own fonts, emoji and own styles. */
package cat.kitsune.tube;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DeflaterOutputStream;

public final class LettersTest {

    private static int passed, failed;

    private static void check(boolean good, String what) {
        if (good) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        woff();
        emoji();
        styles();
        System.out.println("fonts and styles: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void woff() throws Exception {
        byte[] table = new byte[200];
        Arrays.fill(table, (byte) 7);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(packed)) {
            out.write(table);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream file = new DataOutputStream(bytes);
        file.writeInt(0x774F4646);
        file.writeInt(0x00010000);
        file.writeInt(64 + packed.size());
        file.writeShort(1);
        file.write(new byte[30]);
        file.writeInt(0x676C7966);
        file.writeInt(64);
        file.writeInt(packed.size());
        file.writeInt(table.length);
        file.writeInt(1234);
        packed.writeTo(file);
        byte[] sfnt = Woff.unpack(bytes.toByteArray());
        check(sfnt.length == 28 + 200, "size of the unpacked font");
        check(sfnt[1] == 1 && sfnt[5] == 1, "flavor and table count");
        check(Arrays.equals(Arrays.copyOfRange(sfnt, 28, 228), table), "table bytes");
        byte[] cut = Arrays.copyOf(bytes.toByteArray(), 70);
        try {
            Woff.unpack(cut);
            check(false, "a cut file is refused");
        } catch (IllegalArgumentException expected) {
            check(true, "a cut file is refused");
        }
    }

    private static String runs(String text) {
        List<int[]> found = EmojiRuns.find(text, c -> c >= 0x1F000);
        StringBuilder out = new StringBuilder();
        for (int[] run : found) out.append(run[0]).append('-').append(run[1]).append(' ');
        return out.toString().trim();
    }

    private static void emoji() {
        check(runs("abc 123").isEmpty(), "plain text");
        check(runs("a\uD83D\uDE00b").equals("1-3"), "one face");
        check(runs("\uD83D\uDE00\uD83D\uDE00").equals("0-4"), "neighbours are joined");
        check(runs("\uD83D\uDC68\u200D\uD83D\uDCBB").equals("0-5"), "joined sequence");
        check(runs("\uD83D\uDC4D\uD83C\uDFFD!").equals("0-4"), "skin tone");
        check(runs("\u2764\uFE0F").equals("0-2"), "heart asked to be a picture");
        check(runs("\u2764\uFE0E").isEmpty(), "heart asked to be text");
        check(runs("1\uFE0F\u20E3").equals("0-3"), "key cap");
    }

    private static void styles() throws Exception {
        CustomStyle s = CustomStyle.parse("{\"name\":\"x\",\"base\":\"glass\",\"mark\":\"ring\",\"corners\":8,"
                + "\"light\":{\"accent\":\"#FF0000\"}}");
        check(s.base == 1 && s.mark == 5 && s.corners == 8, "fields");
        check(s.light[CustomStyle.ACCENT] == 0xFFFF0000 && s.dark[CustomStyle.ACCENT] == 0, "colours");
        for (String bad : new String[] {"", "[]", "{\"base\":\"glass\"}", "{\"name\":\"x\",\"base\":\"no\"}",
                "{\"name\":\"x\",\"base\":\"dots\",\"colour\":1}",
                "{\"name\":\"x\",\"base\":\"dots\",\"corners\":99}",
                "{\"name\":\"x\",\"base\":\"dots\",\"light\":{\"page\":\"red\"}}"}) {
            try {
                CustomStyle.parse(bad);
                check(false, "refused: " + bad);
            } catch (IllegalArgumentException expected) {
                check(true, "refused");
            }
        }
        java.io.File[] examples = Paths.get("docs/styles").toFile().listFiles();
        check(examples != null && examples.length >= 2, "examples are there");
        for (java.io.File example : examples) {
            CustomStyle.parse(new String(Files.readAllBytes(example.toPath()), "UTF-8"));
            check(true, example.getName());
        }
    }
}
