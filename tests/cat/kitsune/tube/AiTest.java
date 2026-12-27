/*
 * KitsuTube (GPL-3.0). The assistant's tests: the server's answers and writing the settings. Run from the repository's folder.
 */
package cat.kitsune.tube;

import java.io.BufferedReader;
import java.io.StringReader;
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
        validating(core);
        server(core);
        applying(core);
        System.out.println("assistant: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The model's text is taken only when every key, type, range and choice is right. */
    private static void validating(AiCore core) {
        for (String good : new String[] {"{\"changes\":[{\"key\":\"snow\",\"value\":true}]}",
                "{\"changes\":[{\"key\":\"snow_speed\",\"value\":250},{\"key\":\"theme\",\"value\":\"dark\"}]}",
                "{\"clarify\":\"Что именно?\"}", "{\"none\":true}"}) {
            check("taken: " + good, true, takes(core, good));
        }
        String snow = "{\"key\":\"snow\",\"value\":true}";
        for (String bad : new String[] {
                "{\"changes\":[{\"key\":\"pin\",\"value\":true}]}",
                "{\"changes\":[{\"key\":\"snow\",\"value\":true,\"extra\":1}]}",
                "{\"changes\":[" + snow + "],\"extra\":1}",
                "{\"changes\":[{\"key\":\"snow\",\"value\":\"true\"}]}",
                "{\"changes\":[{\"key\":\"snow\",\"value\":1}]}",
                "{\"changes\":[{\"key\":\"snow_speed\",\"value\":251}]}",
                "{\"changes\":[{\"key\":\"snow_speed\",\"value\":29}]}",
                "{\"changes\":[{\"key\":\"snow_speed\",\"value\":100.5}]}",
                "{\"changes\":[{\"key\":\"theme\",\"value\":2}]}",
                "{\"changes\":[{\"key\":\"theme\",\"value\":\"pink\"}]}",
                "{\"changes\":[" + snow + "," + snow + "]}",
                "{\"changes\":[" + snow + ",{\"key\":\"pin\",\"value\":true}]}",
                "{\"changes\":[]}", "{\"none\":false}", "[]", "nonsense"}) {
            check("refused: " + bad, false, takes(core, bad));
        }
    }

    private static boolean takes(AiCore core, String text) {
        try {
            core.validate(text, null);
            return true;
        } catch (IllegalArgumentException bad) {
            return false;
        }
    }

    /** The result line of the stream, or the reason there is none. */
    private static String stream(String text) {
        try {
            return AiServer.result(new BufferedReader(new StringReader(text)), Long.MAX_VALUE);
        } catch (AiServer.Failure failure) {
            return failure.why.name();
        } catch (java.io.IOException impossible) {
            return "IO";
        }
    }

    private static String first(int code, String body) {
        try {
            return String.valueOf(AiServer.eventId(code, body));
        } catch (AiServer.Failure failure) {
            return failure.why.name();
        }
    }

    private static String reply(AiCore core, String data) {
        try {
            AiServer.Reply r = AiServer.reply(core, data);
            if (r.chat != null) return "chat " + r.chat;
            if (r.error != null) return "error " + r.error;
            if (r.answer.none) return "none";
            if (r.answer.clarify != null) return "clarify " + r.answer.clarify;
            return "changes " + r.answer.changes.size();
        } catch (IllegalArgumentException bad) {
            return "refused";
        }
    }

    private static void server(AiCore core) {
        String line = "[{\"changes\": [{\"key\": \"snow\", \"value\": true}]}]";
        check("the server's stream", line, stream("event: complete\ndata: " + line + "\n\n"));
        check("heartbeats are passed over", line,
                stream("event: heartbeat\ndata: null\n\nevent: heartbeat\ndata: null\n\n"
                        + "event: complete\ndata: " + line + "\n"));
        check("an error event", "BROKEN", stream("event: error\ndata: null\n"));
        check("a stream cut short", "BROKEN", stream("event: heartbeat\ndata: null\n"));

        check("the id", "abc123", first(200, "{\"event_id\":\"abc123\"}"));
        check("a page means waking", "null", first(200, "<!DOCTYPE html><html></html>"));
        check("so does 5xx", "null", first(503, "{\"detail\":\"x\"}"));
        check("a refusal does not", "REFUSED", first(400, "{\"detail\":\"x\"}"));
        check("an id is not a path", "REFUSED", first(200, "{\"event_id\":\"../x\"}"));

        check("changes", "changes 1", reply(core, line));
        check("talk", "chat Привет", reply(core, "[{\"chat\":\"Привет\"}]"));
        check("error", "error занят", reply(core, "[{\"error\":\"занят\"}]"));
        check("none", "none", reply(core, "[{\"none\":true}]"));
        check("clarify", "clarify Что?", reply(core, "[{\"clarify\":\"Что?\"}]"));
        check("talk with a change in it", "refused",
                reply(core, "[{\"chat\":\"ок\",\"changes\":[{\"key\":\"snow\",\"value\":true}]}]"));
        check("talk that is not text", "refused", reply(core, "[{\"chat\":5}]"));
        check("one bad change refuses all", "refused", reply(core,
                "[{\"changes\":[{\"key\":\"snow\",\"value\":true},{\"key\":\"cat\",\"value\":3}]}]"));
        check("not a list", "refused", reply(core, "{\"none\":true}"));

        check("the request", "{\"data\":[\"включи снег\",\"{\\\"snow\\\":false}\"]}",
                AiServer.body("включи снег", AiJson.object("snow", false)));
        check("https", "https://a.example/x", AiServer.address(" https://a.example/x/ "));
        for (String bad : new String[] {"http://a.example", "a.example", "https://", "https://u:p@a.example",
                "https://a.example/?k=1"}) {
            check("not an address: " + bad, null, AiServer.address(bad));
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

        List<AiApply.Row> needs = rows(core, store, "wave_length", "dense");
        check("nothing to do is said so", 0, rows(core, store, "no_ads", true).size());
        check("a switch that is on already is not listed", 1, needs.size());
        store.put("kitsutube", "wave", false);
        check("one that is off is", 2, rows(core, store, "wave_length", "dense").size());
        store.put("kitsutube", "wave", null);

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
