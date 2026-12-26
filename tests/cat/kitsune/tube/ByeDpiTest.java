package cat.kitsune.tube;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/** Run on a computer: javac the two files into a folder, then java cat.kitsune.tube.ByeDpiTest. */
public final class ByeDpiTest {

    private static int failed, passed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private static boolean refused(String line) {
        try {
            ByeDpiPlan.parse(line);
            return false;
        } catch (IllegalArgumentException no) {
            return true;
        }
    }

    private static ByeDpiPlan.Score score(ByeDpiPlan.Preset preset, int passed) {
        return new ByeDpiPlan.Score(preset, passed, 3, 10);
    }

    public static void main(String[] args) throws Exception {
        parameters();
        choice();
        networks();
        restarts();
        timeouts();
        report();
        stuck();
        if (System.getProperty("byedpi") != null) real(System.getProperty("byedpi"));
        System.out.println("ByeDPI: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void stuck() {
        ByeDpiPlan.Stuck one = new ByeDpiPlan.Stuck();
        check("one failure is not stuck", !one.failed(0));
        check("not before a minute", !one.failed(30_000) && !one.failed(59_000));
        check("stuck after a minute of failures", one.failed(61_000));
        one.ok();
        check("a success starts over", !one.failed(62_000) && !one.failed(100_000) && !one.failed(121_000));
        check("and counts a minute again", one.failed(122_000));
        ByeDpiPlan.Stuck rare = new ByeDpiPlan.Stuck();
        check("rare failures do not add up", !rare.failed(0) && !rare.failed(70_000) && !rare.failed(140_000)
                && !rare.failed(210_000));
    }

    private static void parameters() {
        check("words", ByeDpiPlan.parse("  --split 1+s   --disorder 1 ").equals(List.of("--split", "1+s", "--disorder", "1")));
        check("quotes", ByeDpiPlan.parse("-H ':a.com b.com'").equals(List.of("-H", ":a.com b.com")));
        check("negative offset is a value", ByeDpiPlan.parse("--fake -1").size() == 2);
        check("empty", ByeDpiPlan.parse("").isEmpty());
        check("unclosed quote", refused("-H ':a"));
        for (String bad : new String[]{"--ip 0.0.0.0", "--ip=0.0.0.0", "-i 0.0.0.0", "-i0.0.0.0", "-p 80", "--port 80",
                "--po 80", "-D", "--daemon", "-E", "--trans", "-w x", "-P /tmp/x", "--protect-path x", "-y f",
                "--cache-dump f", "-Ni0.0.0.0", "-ND", "--"}) {
            check("refused " + bad, refused(bad));
        }
        for (String good : new String[]{"-s1+s", "--auto=torst --timeout 3", "-Ku", "-o1 -a1", "-r 1+s -At -d1"}) {
            check("allowed " + good, !refused(good));
        }
        for (ByeDpiPlan.Preset preset : ByeDpiPlan.PRESETS) {
            check("preset parses: " + preset.id, !refused(preset.args));
            check("preset found: " + preset.id, ByeDpiPlan.preset(preset.id) == preset);
        }
        check("unknown preset falls back", ByeDpiPlan.preset("nothing") == ByeDpiPlan.PRESETS[0]);
        List<String> command = ByeDpiPlan.command("/x/libbyedpi.so", 4321, "/x/p.sock", "--split 1+s");
        check("listens on this phone only", String.join(" ", command)
                .equals("/x/libbyedpi.so --ip 127.0.0.1 --port 4321 --protect-path /x/p.sock --split 1+s"));
        check("no protect path for a check", !ByeDpiPlan.command("p", 1, null, "").contains("--protect-path"));
    }

    private static void choice() {
        ByeDpiPlan.Preset[] three = {ByeDpiPlan.PRESETS[0], ByeDpiPlan.PRESETS[1], ByeDpiPlan.PRESETS[2]};
        List<String> tried = new ArrayList<>();
        ByeDpiPlan.Score won = ByeDpiPlan.choose(three, p -> {
            tried.add(p.id);
            return score(p, p == three[1] ? 3 : 2);
        }, () -> false);
        check("the first full one wins", won != null && won.preset == three[1]);
        check("and no more are tried", tried.size() == 2);
        check("half working is not working", ByeDpiPlan.choose(three, p -> score(p, 2), () -> false) == null);
        ByeDpiPlan.Score after = ByeDpiPlan.choose(three, p -> {
            if (p == three[0]) throw new IOException("did not start");
            return score(p, 3);
        }, () -> false);
        check("one that does not start is skipped", after != null && after.preset == three[1]);
        check("cancelled", ByeDpiPlan.choose(three, p -> score(p, 3), () -> true) == null);
    }

    private static void networks() {
        check("first network, nothing saved", ByeDpiPlan.onNetwork(null, "wifi", false, null, false) == ByeDpiPlan.TEST);
        check("first network, saved", ByeDpiPlan.onNetwork(null, "wifi", false, "split", false) == ByeDpiPlan.RECONNECT);
        check("same network", ByeDpiPlan.onNetwork("wifi", "wifi", false, "split", true) == ByeDpiPlan.NOTHING);
        check("another Wi-Fi", ByeDpiPlan.onNetwork("wifi", "wifi", false, "split", false) == ByeDpiPlan.RECONNECT);
        check("to mobile, unknown", ByeDpiPlan.onNetwork("wifi", "mobile", false, null, false) == ByeDpiPlan.TEST);
        check("manual never tests", ByeDpiPlan.onNetwork("wifi", "mobile", true, null, false) == ByeDpiPlan.RECONNECT);
        check("no network", ByeDpiPlan.onNetwork("wifi", null, false, null, false) == ByeDpiPlan.NOTHING);
    }

    private static void restarts() {
        ByeDpiPlan.Restarts restarts = new ByeDpiPlan.Restarts(3, 1000);
        check("three restarts", restarts.allow(0) && restarts.allow(1) && restarts.allow(2));
        check("not a fourth", !restarts.allow(3));
        check("again after a while", restarts.allow(1500));
    }

    /**
     * On CI: every preset against a ByeDPI built from the same source for the computer. Each must be
     * accepted and listen; what gets through from the runner to the real hosts is printed, and at least
     * one preset must open all of them.
     */
    private static void real(String program) throws Exception {
        InetAddress here = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        int full = 0;
        for (ByeDpiPlan.Preset preset : ByeDpiPlan.PRESETS) {
            int port;
            try (ServerSocket free = new ServerSocket(0, 1, here)) {
                port = free.getLocalPort();
            }
            Process proxy = new ProcessBuilder(ByeDpiPlan.command(program, port, null, preset.args))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
            boolean listens = false;
            for (int i = 0; i < 40 && !listens && proxy.isAlive(); i++) {
                try (Socket one = new Socket(here, port)) {
                    listens = true;
                } catch (IOException notYet) {
                    Thread.sleep(50);
                }
            }
            check("ByeDPI accepts " + preset.id, listens);
            int opened = 0;
            StringBuilder line = new StringBuilder(preset.id + ":");
            for (ByeDpiPlan.Target target : ByeDpiPlan.TARGETS) {
                boolean ok = listens && ByeDpiPlan.probe(port, InetAddress.getByName(target.host), target, 8000);
                if (ok) opened++;
                line.append(' ').append(target.host).append(ok ? " ok" : " -");
            }
            System.out.println(line);
            if (opened == ByeDpiPlan.TARGETS.length) full++;
            proxy.destroy();
        }
        check("some preset opens every host", full > 0);
    }

    private static void report() throws Exception {
        InetAddress here = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        ByeDpiPlan.Target target = ByeDpiPlan.TARGETS[0];
        check("short host name", ByeDpiPlan.brief(target).equals("youtube"));
        try (ServerSocket silent = new ServerSocket(0, 4, here)) {
            String why = ByeDpiPlan.why(silent.getLocalPort(), here, target, 400);
            check("says where it stopped: " + why, why != null && why.startsWith("соединение: "));
        }
        String masked = ByeDpiPlan.masked("connect 203.0.113.7 and 2001:db8::1 failed");
        check("no addresses in the log: " + masked, !masked.contains("203.0") && !masked.contains("db8"));
    }

    private static void timeouts() throws Exception {
        InetAddress here = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        ByeDpiPlan.Target target = new ByeDpiPlan.Target("www.youtube.com", "/", 0);
        // a proxy that accepts and never says a word
        try (ServerSocket silent = new ServerSocket(0, 4, here)) {
            long began = System.currentTimeMillis();
            check("silent proxy fails", !ByeDpiPlan.probe(silent.getLocalPort(), here, target, 500));
            check("within the timeout", System.currentTimeMillis() - began < 3000);
        }
        // a proxy that connects, then a host that never answers the handshake
        try (ServerSocket mute = new ServerSocket(0, 4, here)) {
            Thread proxy = new Thread(() -> {
                try (Socket one = mute.accept()) {
                    one.getInputStream().readNBytes(3);
                    one.getOutputStream().write(new byte[]{5, 0});
                    one.getInputStream().readNBytes(10);
                    one.getOutputStream().write(new byte[]{5, 0, 0, 1, 0, 0, 0, 0, 0, 0});
                    Thread.sleep(3000);
                } catch (Exception over) {
                    // the test has moved on
                }
            });
            proxy.setDaemon(true);
            proxy.start();
            long began = System.currentTimeMillis();
            check("silent host fails", !ByeDpiPlan.probe(mute.getLocalPort(), here, target, 700));
            check("within its timeout", System.currentTimeMillis() - began < 2800);
        }
        int closed;
        try (ServerSocket gone = new ServerSocket(0, 1, here)) {
            closed = gone.getLocalPort();
        }
        check("no proxy at all", !ByeDpiPlan.probe(closed, here, target, 500));
    }
}
