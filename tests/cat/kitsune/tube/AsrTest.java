package cat.kitsune.tube;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Runs the real model on a recording: library, model, vad, raw 16 kHz mono s16le, language, a word to hear. */
public final class AsrTest {
    public static void main(String[] args) throws Exception {
        System.load(new File(args[0]).getAbsolutePath());
        long models = Asr.load(args[1], args[2], 2);
        if (models == 0) throw new AssertionError("the model did not load");
        long session = Asr.start(models, args[4]);
        if (session == 0) throw new AssertionError("no session for " + args[4]);
        ByteBuffer raw = ByteBuffer.wrap(Files.readAllBytes(new File(args[3]).toPath())).order(ByteOrder.LITTLE_ENDIAN);
        Asr heard = new Asr();
        short[] part = new short[1600];
        while (raw.remaining() >= 2) {
            int n = 0;
            while (n < part.length && raw.remaining() >= 2) part[n++] = raw.getShort();
            take(heard, Asr.push(session, part, n));
        }
        take(heard, Asr.finish(session));
        Asr.end(session);
        System.out.println("heard: " + heard.text());
        if (!heard.text().toLowerCase().contains(args[5])) throw new AssertionError("the speech was not recognized");
    }

    private static void take(Asr heard, byte[] answer) {
        if (answer != null && answer.length > 2) System.out.println(new String(answer, StandardCharsets.UTF_8));
        heard.take(answer);
    }
}
