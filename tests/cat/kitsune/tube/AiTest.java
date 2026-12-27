/*
 * KitsuTube (GPL-3.0). The assistant's tests: the same as the Python version (tests/ai/golden.json),
 * and writing the settings. Run from the repository's folder.
 */
package cat.kitsune.tube;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class AiTest {

    private static int passed, failed;

    private static void check(String what, Object want, Object got) {
        if (Objects.equals(want, got)) passed++;
        else {
            failed++;
            System.out.println("FAILED " + what + "\n  want " + want + "\n  got  " + got);
        }
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        AiCore core = new AiCore(read("assistant/settings.json"));
        Map<?, ?> golden = (Map<?, ?>) AiJson.parse(read("tests/ai/golden.json"));
        parity(core, golden);
        applying(core);
        System.out.println("assistant: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    @SuppressWarnings("unchecked")
    private static void parity(AiCore core, Map<?, ?> golden) {
        check("system prompt", golden.get("system"), AiCore.SYSTEM);
        Map<String, Object> state = (Map<String, Object>) golden.get("state");
        for (Object one : (List<?>) golden.get("searches")) {
            Map<?, ?> g = (Map<?, ?>) one;
            String phrase = AiCore.cut((String) g.get("phrase"));
            List<String> found = core.search(phrase);
            check("found for " + phrase, g.get("found"), found);
            List<String> offered = (List<String>) g.get("found");
            check("prompt for " + phrase, g.get("prompt"), core.userPrompt(phrase, offered, state));
            check("schema for " + phrase, g.get("schema"), AiJson.write(core.jsonSchema(offered)));
        }
        List<String> offered = (List<String>) golden.get("offered");
        for (Object one : (List<?>) golden.get("answers")) {
            Map<?, ?> g = (Map<?, ?>) one;
            boolean ok = true;
            try {
                core.validate((String) g.get("text"), offered);
            } catch (IllegalArgumentException bad) {
                ok = false;
            }
            check("answer " + g.get("text"), g.get("ok"), ok);
        }
        check("an unusable answer asks again", AiCore.UNCLEAR,
                core.answer("{\"changes\":[{\"key\":\"pin\",\"value\":1}]}", offered).clarify);
        for (Object one : (List<?>) golden.get("plans")) {
            Map<?, ?> g = (Map<?, ?>) one;
            List<AiCore.Change> changes = new ArrayList<>();
            for (Object each : (List<?>) g.get("changes")) {
                Map<?, ?> c = (Map<?, ?>) each;
                changes.add(new AiCore.Change((String) c.get("key"), c.get("value")));
            }
            List<Object> got = new ArrayList<>();
            for (AiApply.Row row : AiApply.plan(core, (Map<String, Object>) g.get("state"), changes)) {
                got.add(Arrays.asList(row.setting.id, row.before, row.after));
            }
            check("plan " + g.get("changes"), g.get("planned"), got);
        }
    }

    private static final class Memory implements AiApply.Store {
        final Map<String, Object> saved = new HashMap<>();

        @Override
        public Object get(String file, String key) {
            return saved.get(file + "/" + key);
        }

        @Override
        public void put(String file, String key, Object value) {
            if (value == null) saved.remove(file + "/" + key);
            else saved.put(file + "/" + key, value);
        }
    }

    private static List<AiApply.Row> rows(AiCore core, Memory store, Object... pairs) {
        List<AiCore.Change> changes = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) changes.add(new AiCore.Change((String) pairs[i], pairs[i + 1]));
        return AiApply.plan(core, AiApply.state(core, store, true), changes);
    }

    private static void applying(AiCore core) {
        Set<String> none = new HashSet<>();
        Memory store = new Memory();
        for (AiCore.Setting s : core.schema.values()) {
            check("default of " + s.id, s.fallback, AiApply.state(core, store, true).get(s.id));
        }

        store.put("kitsutube", "theme", 1);
        Map<String, Object> was = new HashMap<>(store.saved);
        String record = AiApply.apply(rows(core, store, "theme", "dark", "snow_speed", 200L, "no_shorts", true,
                "no_ads", false), none, store, "own.package");
        check("enum is saved as its number", 2, store.saved.get("kitsutube/theme"));
        check("number is saved as int", 200, store.saved.get("kitsutube/snow_speed"));
        check("the switch it needs", true, store.saved.get("kitsutube/snow"));
        check("shorts: own switch", true, store.saved.get("kitsutube/no_shorts"));
        check("shorts: the button", true, store.saved.get("kitsutube/hide_shorts"));
        check("shorts: the patches", true, store.saved.get("morphe_prefs/morphe_hide_shorts_home"));
        check("shorts: resuming", true, store.saved.get("morphe_prefs/morphe_disable_shorts_resuming_on_startup"));
        check("every key of a patch", false, store.saved.get("morphe_prefs/morphe_hide_player_popup_ads"));
        check("undo names the settings", 5, AiApply.undo(record, store).size());
        check("undo leaves things as they were", was, store.saved);

        record = AiApply.apply(rows(core, store, "hide_you", true, "download_button", false), none, store, "own.package");
        check("settings button with the tab", true, store.saved.get("morphe_prefs/morphe_show_settings_button"));
        check("downloader's name", "own.package", store.saved.get("morphe_prefs/morphe_external_downloader_name"));
        AiApply.undo(record, store);
        check("undo of those", was, store.saved);

        List<AiApply.Row> dangerous = rows(core, store, "route", "off", "cat", true);
        record = AiApply.apply(dangerous, none, store, "p");
        check("danger unconfirmed is not written", null, store.saved.get("kitsutube/route"));
        check("the rest is", true, store.saved.get("kitsutube/cat"));
        AiApply.undo(record, store);
        check("only danger, unconfirmed: nothing", null,
                AiApply.apply(rows(core, store, "updates", false), none, store, "p"));
        AiApply.apply(dangerous, new HashSet<>(Arrays.asList("route")), store, "p");
        check("danger confirmed", 0, store.saved.get("kitsutube/route"));
        AiApply.apply(rows(core, store, "byedpi", true), new HashSet<>(Arrays.asList("byedpi")), store, "p");
        check("byedpi's key", true, store.saved.get("kitsutube/byedpi_on"));

        store.put("kitsutube", "route", 4);
        check("server route with the account", "server", AiApply.state(core, store, true).get("route"));
        check("and without it", "auto", AiApply.state(core, store, false).get("route"));
        store.put("kitsutube", "route", 1);
        check("an old mode", "auto", AiApply.state(core, store, true).get("route"));
        store.put("kitsutube", "accent", 7);
        check("own accent", "custom", AiApply.state(core, store, true).get("accent"));
        check("own accent's name", "свой цвет", AiApply.label(core.schema.get("accent"), "custom"));
        check("a number with its unit", "200%", AiApply.label(core.schema.get("snow_speed"), 200L));
    }
}
