package cat.kitsune.tube;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Every scripted answer of the demo has to pass the check the model's answers pass. */
public final class AiDemoTest {

    /** Nothing saved yet: every setting at its default. */
    private static final AiApply.Store EMPTY = new AiApply.Store() {
        @Override public Object get(String file, String key) {
            return null;
        }

        @Override public void put(String file, String key, Object value) {
        }
    };

    public static void main(String[] args) throws Exception {
        AiCore core = new AiCore(new String(Files.readAllBytes(Path.of("assistant/settings.json")),
                StandardCharsets.UTF_8));
        for (String[] one : AiDemo.SCRIPT) {
            AiCore.Answer answer = core.validate(AiDemo.reply(one[0]), null); // throws when it does not fit
            if (!AiDemo.reply(one[0]).equals(one[1])) throw new AssertionError(one[0]);
            if (answer.changes.isEmpty() && answer.clarify == null && !answer.none) throw new AssertionError(one[0]);
            List<AiApply.Row> rows = AiApply.plan(core, AiApply.state(core, EMPTY, true),
                    answer.changes);
            System.out.println(one[0] + " -> " + rows.size() + " rows");
        }
        if (!AiDemo.reply("  Вырубай ШОРТСЫ, и включи снег! ").equals(AiDemo.SCRIPT[0][1])) {
            throw new AssertionError("case and punctuation");
        }
        core.validate(AiDemo.UNKNOWN, null);
        if (!AiDemo.reply("что-то другое").equals(AiDemo.UNKNOWN)) throw new AssertionError("unknown");
        System.out.println("demo: " + AiDemo.SCRIPT.length + " phrases passed");
    }
}
