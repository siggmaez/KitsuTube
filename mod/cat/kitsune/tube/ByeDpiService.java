/*
 * KitsuTube (GPL-3.0). "ByeDPI": a VPN on this phone alone, for YouTube alone. Its traffic goes
 *
 *     tun -> hev-socks5-tunnel (in this process) -> ByeDPI (a child process, SOCKS5 on 127.0.0.1)
 *
 * and ByeDPI's own connections are taken out of the VPN ("protected"), so that they do not come back.
 * No server of anyone's is involved. The service runs in a process of its own, so that a crash of the
 * native code does not take YouTube with it.
 */
package cat.kitsune.tube;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnService;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class ByeDpiService extends VpnService {

    static final String START = "cat.kitsune.tube.byedpi.START", STOP = "cat.kitsune.tube.byedpi.STOP",
            TEST = "cat.kitsune.tube.byedpi.TEST", HIDDEN = "cat.kitsune.tube.byedpi.HIDDEN",
            REPORT = "cat.kitsune.tube.byedpi.REPORT";

    private static final int PROBE_MS = 6000, MTU = 8500;
    private static final long IDLE_MS = 30 * 60_000L, IDLE_SAVING_MS = 5 * 60_000L;

    private HandlerThread thread;
    private Handler handler;
    private ExecutorService tests, probes;
    private SharedPreferences saved;

    // everything below is touched on the handler's thread only, but for the volatile ones
    private boolean wanted, manual;
    private String presetId = ByeDpiPlan.PRESETS[0].id, custom = "";
    private volatile int generation;
    private volatile Process proxy;
    private int port;
    private ParcelFileDescriptor tun;
    private LocalServerSocket protector;
    private LocalSocket protectorSocket;
    private volatile boolean closed;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback watcher;
    private Network network;
    private String kind;
    private boolean sixth;
    private long idleBytes;
    private String state = "off", using = "", detail = "";
    private final ByeDpiPlan.Restarts restarts = new ByeDpiPlan.Restarts(5, 60_000);
    private final ArrayDeque<String> events = new ArrayDeque<>();

    @Override
    public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("kitsutube-byedpi");
        thread.start();
        handler = new Handler(thread.getLooper());
        tests = Executors.newSingleThreadExecutor();
        probes = Executors.newCachedThreadPool();
        saved = getSharedPreferences("kitsutube_byedpi", Context.MODE_PRIVATE);
        connectivity = getSystemService(ConnectivityManager.class);
        try {
            for (String line : Files.readAllLines(new File(ByeDpi.folder(this), "log.txt").toPath())) {
                events.add(line);
            }
        } catch (IOException none) {
            // the first run
        }
        handler.post(() -> {
            startProtector();
            watchNetwork();
        });
    }

    @Override
    public int onStartCommand(Intent order, int flags, int startId) {
        handler.post(() -> handle(order));
        return START_STICKY;
    }

    private void handle(Intent order) {
        String action = order == null ? null : order.getAction();
        if (action == null) {
            // the system brought the service back after its process died
            wanted = saved.getBoolean("wanted", false);
            manual = saved.getBoolean("manual", false);
            presetId = saved.getString("preset", presetId);
            custom = saved.getString("custom", "");
            if (wanted) {
                note("служба перезапущена системой");
                bringUp();
            } else {
                stopSelf();
            }
            return;
        }
        if (REPORT.equals(action)) {
            note(snapshot());
            if (wanted) set(state, using, detail);
            else stopSelf();
            return;
        }
        if (STOP.equals(action)) {
            shutdown("off", "");
            return;
        }
        if (HIDDEN.equals(action)) {
            if (!wanted) return;
            note("YouTube скрыт; " + snapshot());
            idleBytes = bytes();
            handler.removeCallbacks(idle);
            handler.postDelayed(idle, saving() ? IDLE_SAVING_MS : IDLE_MS);
            return;
        }
        boolean otherManual = order.getBooleanExtra("manual", false);
        String otherPreset = order.getStringExtra("preset");
        String otherCustom = order.getStringExtra("custom");
        boolean changed = manual != otherManual
                || otherManual && (!presetId.equals(otherPreset) || !custom.equals(otherCustom));
        manual = otherManual;
        if (otherPreset != null) presetId = otherPreset;
        if (otherCustom != null) custom = otherCustom;
        if (TEST.equals(action)) {
            test();
            return;
        }
        handler.removeCallbacks(idle);
        if (wanted && !changed && proxy != null && proxy.isAlive() && tun != null) return;
        // nothing helped on this network: coming back to YouTube does not search it all over again
        if (wanted && !changed && state.equals("failed")) return;
        wanted = true;
        keep();
        bringUp();
    }

    private void keep() {
        saved.edit().putBoolean("wanted", wanted).putBoolean("manual", manual).putString("preset", presetId)
                .putString("custom", custom).apply();
    }

    // ------------------------------------------------------------- up and down

    /** The preset in use now: the user's in manual mode, else the one found for this kind of network. */
    private ByeDpiPlan.Preset current() {
        if (!manual) return ByeDpiPlan.preset(saved.getString("best_" + kind(), ByeDpiPlan.PRESETS[0].id));
        if (presetId.equals("custom")) return new ByeDpiPlan.Preset("custom", "Свои параметры", custom);
        return ByeDpiPlan.preset(presetId);
    }

    private String kind() {
        return kind == null ? "wifi" : kind;
    }

    private void bringUp() {
        if (tun == null && ByeDpi.otherVpn(this)) {
            shutdown("error", "Активен другой VPN. Отключите его и включите ByeDPI снова.");
            return;
        }
        if (VpnService.prepare(this) != null) {
            shutdown("error", "Нет разрешения на VPN. Выключите и включите ByeDPI снова.");
            return;
        }
        learnNetwork();
        ByeDpiPlan.Preset preset = current();
        set("starting", preset.name, "");
        try {
            port = freePort();
            startProxy(preset.args);
            startTunnel();
        } catch (IOException | RuntimeException | UnsatisfiedLinkError failed) {
            note("не запустился: " + failed.getClass().getSimpleName());
            shutdown("error", failed instanceof IllegalArgumentException ? failed.getMessage()
                    : "Не удалось запустить. Подробности в логе.");
            return;
        }
        note("включён, стратегия «" + preset.name + "», сеть " + label(kind()));
        if (!manual && !saved.contains("best_" + kind()) && !saving()) test();
        else set("working", preset.name, "");
    }

    /** The network under us, when the callback has not said it yet. */
    private void learnNetwork() {
        if (network != null) return;
        Network active = connectivity.getActiveNetwork();
        NetworkCapabilities what = active == null ? null : connectivity.getNetworkCapabilities(active);
        if (what != null && !what.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            network = active;
            kind = what.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "mobile" : "wifi";
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}))) {
            return free.getLocalPort();
        }
    }

    /** ByeDPI listening on the port, or an IOException. */
    private Process launch(int at, String args) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(ByeDpiPlan.command(
                getApplicationInfo().nativeLibraryDir + "/libbyedpi.so", at, socketPath(), args));
        builder.redirectErrorStream(true);
        Process started = builder.start();
        String[] last = {""};
        Thread drain = new Thread(() -> {
            // what it prints may name addresses: only the last line is held, for a failed start, masked
            try (BufferedReader out = new BufferedReader(
                    new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = out.readLine()) != null; ) {
                    if (!line.trim().isEmpty()) last[0] = line.trim();
                }
            } catch (IOException gone) {
                // it has ended
            }
        });
        drain.setDaemon(true);
        drain.start();
        for (int i = 0; i < 40; i++) {
            if (!started.isAlive()) break;
            try (Socket one = new Socket(java.net.Proxy.NO_PROXY)) {
                one.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), at), 200);
                return started;
            } catch (IOException notYet) {
                Dpi.pause(50);
            }
        }
        boolean alive = started.isAlive();
        String ended = alive ? "не слушает порт" : "вышел с кодом " + started.exitValue();
        started.destroy();
        Dpi.pause(100);
        String said = ByeDpiPlan.masked(last[0]);
        handler.post(() -> note("ByeDPI " + ended + (said.isEmpty() ? "" : ": " + said)));
        throw new IOException("byedpi did not start: check the options");
    }

    private void startProxy(String args) throws IOException {
        killProxy();
        Process started = launch(port, args);
        proxy = started;
        Thread watchdog = new Thread(() -> {
            try {
                started.waitFor();
            } catch (InterruptedException stop) {
                return;
            }
            handler.post(() -> died(started));
        });
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private void died(Process which) {
        if (proxy != which || !wanted) return;
        proxy = null;
        if (!restarts.allow(System.currentTimeMillis())) {
            note("прокси падает снова и снова, остановлен; " + snapshot());
            shutdown("failed", "ByeDPI несколько раз подряд упал. Смените стратегию.");
            return;
        }
        note("прокси упал (код " + (which.isAlive() ? "?" : String.valueOf(which.exitValue())) + "), перезапуск");
        try {
            startProxy(current().args);
        } catch (IOException | RuntimeException failed) {
            shutdown("error", "Прокси не перезапустился.");
        }
    }

    private void killProxy() {
        Process old = proxy;
        proxy = null;
        if (old != null) old.destroy();
    }

    private void startTunnel() throws IOException {
        stopTunnel();
        Builder builder = new Builder()
                .setSession("KitsuTube ByeDPI")
                .setMtu(MTU)
                .setMetered(false)
                .addAddress("198.18.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .addDnsServer("8.8.4.4");
        sixth = hasSixth();
        if (sixth) builder.addAddress("fc00::1", 128).addRoute("::", 0);
        try {
            builder.addAllowedApplication(getPackageName());
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            throw new IOException(impossible);
        }
        tun = builder.establish();
        if (tun == null) throw new IOException("no tun");
        File config = new File(ByeDpi.folder(this), "tun.yml");
        write(config, "tunnel:\n  mtu: " + MTU + "\nsocks5:\n  port: " + port
                + "\n  address: 127.0.0.1\n  udp: 'udp'\nmisc:\n  log-level: warn\n");
        if (!Tun.TProxyStartService(config.getAbsolutePath(), tun.getFd())) throw new IOException("tunnel did not start");
    }

    private void stopTunnel() {
        if (tun == null) return;
        try {
            if (Tun.TProxyIsRunning()) Tun.TProxyStopService();
        } catch (UnsatisfiedLinkError never) {
            Log.w("KitsuTube", "no tunnel library", never);
        }
        try {
            tun.close();
        } catch (IOException closed) {
            // already closed
        }
        tun = null;
    }

    private void shutdown(String why, String words) {
        if (tun != null) note("перед остановкой: " + snapshot());
        generation++;
        wanted = false;
        keep();
        handler.removeCallbacks(idle);
        stopTunnel();
        killProxy();
        set(why, "", words);
        if (!why.equals("off")) note(words);
        else note("выключен");
        stopSelf();
    }

    @Override
    public void onRevoke() {
        handler.post(() -> shutdown("error", "VPN отключён системой или другим приложением."));
    }

    @Override
    public void onTaskRemoved(Intent root) {
        handler.post(() -> shutdown("off", ""));
    }

    @Override
    public void onDestroy() {
        closed = true;
        generation++;
        if (watcher != null) connectivity.unregisterNetworkCallback(watcher);
        handler.post(() -> {
            stopTunnel();
            killProxy();
            stopProtector();
            thread.quitSafely();
        });
        tests.shutdown();
        super.onDestroy();
    }

    // ------------------------------------------------------------ the battery

    private boolean saving() {
        PowerManager power = getSystemService(PowerManager.class);
        return power != null && power.isPowerSaveMode();
    }

    private long bytes() {
        if (tun == null) return 0;
        long[] now = Tun.TProxyGetStats();
        return now == null || now.length < 4 ? 0 : now[1] + now[3];
    }

    /** YouTube has been out of sight for a while: with nothing flowing (no background play), rest. */
    private final Runnable idle = new Runnable() {
        @Override
        public void run() {
            long now = bytes();
            if (now - idleBytes > 256 * 1024) {
                idleBytes = now;
                handler.postDelayed(this, saving() ? IDLE_SAVING_MS : IDLE_MS);
                return;
            }
            shutdown("paused", "Пауза в фоне: включится, когда откроете YouTube.");
        }
    };

    /** How things stand this moment, for the log: no addresses, only what and how much. */
    private String snapshot() {
        StringBuilder out = new StringBuilder("состояние ").append(state)
                .append(", прокси ").append(proxy != null && proxy.isAlive() ? "жив" : "нет")
                .append(", туннель ").append(tun != null ? "есть" : "нет")
                .append(", сеть ").append(label(kind())).append(hasSixth() ? ", IPv6" : ", без IPv6");
        try {
            long[] now = tun == null ? null : Tun.TProxyGetStats();
            if (now != null && now.length >= 4) {
                out.append(", ушло ").append(now[0]).append(" пак./").append(now[1] / 1024)
                        .append(" КБ, пришло ").append(now[2]).append(" пак./").append(now[3] / 1024).append(" КБ");
            }
        } catch (UnsatisfiedLinkError never) {
            out.append(", библиотека туннеля не загрузилась");
        }
        return out.toString();
    }

    // ------------------------------------------------------------ the network

    private void watchNetwork() {
        NetworkRequest request = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build();
        watcher = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(Network now, NetworkCapabilities what) {
                changed(now, what.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "mobile" : "wifi");
            }
        };
        connectivity.registerBestMatchingNetworkCallback(request, watcher, handler);
    }

    private void changed(Network now, String nowKind) {
        boolean same = now.equals(network);
        String before = kind;
        network = now;
        kind = nowKind;
        if (!wanted || same && nowKind.equals(before)) return;
        int what = ByeDpiPlan.onNetwork(before, nowKind, manual, saved.getString("best_" + nowKind, null), same);
        if (what == ByeDpiPlan.NOTHING) return;
        note("сеть: " + label(nowKind) + "; до смены " + snapshot());
        generation++;
        if (what == ByeDpiPlan.TEST && saving()) what = ByeDpiPlan.RECONNECT;
        // after a failed search there is no tunnel: the new network gets a new one
        bringUp();
        if (what == ByeDpiPlan.TEST && !state.equals("searching") && tun != null) test();
    }

    private boolean hasSixth() {
        LinkProperties links = network == null ? null : connectivity.getLinkProperties(network);
        if (links == null) return false;
        for (LinkAddress one : links.getLinkAddresses()) {
            InetAddress address = one.getAddress();
            // 2000::/3, an address of the wider network
            if (address instanceof Inet6Address && (address.getAddress()[0] & 0xe0) == 0x20) return true;
        }
        return false;
    }

    private static String label(String kind) {
        return kind.equals("mobile") ? "мобильная" : "Wi-Fi";
    }

    // --------------------------------------------------------------- the check

    private void test() {
        final int mine = ++generation;
        learnNetwork();
        final boolean byHand = manual;
        final String forKind = kind();
        final ByeDpiPlan.Preset[] presets = byHand ? new ByeDpiPlan.Preset[]{current()} : ByeDpiPlan.PRESETS;
        set("searching", "", "Проверяю стратегии…");
        note("проверка, сеть " + label(forKind));
        tests.execute(() -> {
            InetAddress[] to = new InetAddress[ByeDpiPlan.TARGETS.length];
            for (int i = 0; i < to.length; i++) to[i] = address(ByeDpiPlan.TARGETS[i].host);
            for (int i = 0; i < to.length; i++) {
                if (to[i] == null) {
                    final String which = ByeDpiPlan.brief(ByeDpiPlan.TARGETS[i]);
                    handler.post(() -> note("DNS не ответил для " + which));
                    handler.post(() -> {
                        if (mine == generation) tested(null, forKind, byHand, "Нет сети или не отвечает DNS.");
                    });
                    return;
                }
            }
            // how it goes with ByeDPI changing nothing: tells a filter from a plain lack of network
            try {
                measure(new ByeDpiPlan.Preset("plain", "без обхода", ""), to);
                if (mine != generation) return;
            } catch (IOException broken) {
                handler.post(() -> note("проверка без обхода не запустилась"));
            }
            int[] number = {0};
            ByeDpiPlan.Score won = ByeDpiPlan.choose(presets, preset -> {
                handler.post(() -> {
                    if (mine == generation) {
                        set("searching", preset.name, "Проверяю " + (++number[0]) + " из " + presets.length);
                    }
                });
                return measure(preset, to);
            }, () -> mine != generation);
            handler.post(() -> {
                if (mine == generation) tested(won, forKind, byHand, null);
            });
        });
    }

    private static InetAddress address(String host) {
        try {
            InetAddress[] all = InetAddress.getAllByName(host);
            for (InetAddress one : all) {
                if (one instanceof Inet4Address) return one;
            }
            return all[0];
        } catch (IOException none) {
            return null;
        }
    }

    /** A ByeDPI of its own for one preset, so that what YouTube is using stays as it is. */
    private ByeDpiPlan.Score measure(ByeDpiPlan.Preset preset, InetAddress[] to) throws IOException {
        int at = freePort();
        Process one = launch(at, preset.args);
        long began = System.currentTimeMillis();
        int passed = 0;
        StringBuilder each = new StringBuilder();
        try {
            Future<?>[] all = new Future<?>[to.length];
            for (int i = 0; i < to.length; i++) {
                final int k = i;
                all[i] = probes.submit(() -> {
                    String why = ByeDpiPlan.why(at, to[k], ByeDpiPlan.TARGETS[k], PROBE_MS);
                    return why == null ? "ok" : why;
                });
            }
            for (int i = 0; i < all.length; i++) {
                String said;
                try {
                    said = String.valueOf(all[i].get(PROBE_MS * 2, TimeUnit.MILLISECONDS));
                } catch (Exception late) {
                    all[i].cancel(true);
                    said = "завис";
                }
                if (said.equals("ok")) passed++;
                each.append(i == 0 ? "" : "; ").append(ByeDpiPlan.brief(ByeDpiPlan.TARGETS[i])).append(' ').append(said);
            }
        } finally {
            one.destroy();
        }
        long took = System.currentTimeMillis() - began;
        String line = "«" + preset.name + "»: " + passed + " из " + to.length + ", " + took + " мс (" + each + ")";
        handler.post(() -> note(line));
        return new ByeDpiPlan.Score(preset, passed, to.length, took);
    }

    private void tested(ByeDpiPlan.Score won, String forKind, boolean byHand, String trouble) {
        if (won != null) {
            if (!byHand) saved.edit().putString("best_" + forKind, won.preset.id).apply();
            note("выбрана «" + won.preset.name + "» для сети " + label(forKind));
            if (!wanted) {
                set("off", "", "Проверено: работает «" + won.preset.name + "».");
                stopSelf();
                return;
            }
            try {
                if (tun == null) {
                    bringUp();
                    return;
                }
                startProxy(won.preset.args);
                set("working", won.preset.name, "");
            } catch (IOException | RuntimeException failed) {
                shutdown("error", "Прокси не запустился с выбранной стратегией.");
            }
            return;
        }
        String words = trouble != null ? trouble : byHand
                ? "С этими параметрами YouTube не открывается. Выберите другие или режим «Авто»."
                : "Ни одна стратегия не помогла. Если YouTube закрыт по IP-адресу или провайдер фильтрует "
                + "иначе, обход может не сработать: попробуйте свой прокси или VPN.";
        note(trouble != null ? trouble : "рабочая стратегия не найдена");
        if (!wanted) {
            set("off", "", words);
            stopSelf();
            return;
        }
        if (!byHand) {
            // YouTube goes on as without the bypass; another network is tried when it comes
            if (trouble == null) saved.edit().remove("best_" + forKind).apply();
            stopTunnel();
            killProxy();
        }
        set("failed", "", words);
    }

    // ----------------------------------------------------------- the protector

    private String socketPath() {
        return new File(ByeDpi.folder(this), "p").getAbsolutePath();
    }

    /** ByeDPI hands each socket it makes over this one (--protect-path), before connecting it. */
    private void startProtector() {
        try {
            new File(socketPath()).delete();
            protectorSocket = new LocalSocket();
            protectorSocket.bind(new LocalSocketAddress(socketPath(), LocalSocketAddress.Namespace.FILESYSTEM));
            protector = new LocalServerSocket(protectorSocket.getFileDescriptor());
        } catch (IOException broken) {
            Log.w("KitsuTube", "byedpi: no protector", broken);
            return;
        }
        LocalServerSocket server = protector;
        Thread accept = new Thread(() -> {
            while (!closed) {
                try (LocalSocket one = server.accept()) {
                    one.setSoTimeout(1000);
                    if (one.getInputStream().read() < 0) continue;
                    FileDescriptor[] handed = one.getAncillaryFileDescriptors();
                    if (handed == null) continue;
                    for (FileDescriptor socket : handed) {
                        try (ParcelFileDescriptor copy = ParcelFileDescriptor.dup(socket)) {
                            protect(copy.getFd());
                        }
                        try {
                            Os.close(socket);
                        } catch (ErrnoException gone) {
                            // closed already
                        }
                    }
                    one.getOutputStream().write(1);
                } catch (IOException over) {
                    if (closed) return;
                }
            }
        }, "kitsutube-protect");
        accept.setDaemon(true);
        accept.start();
    }

    private void stopProtector() {
        try {
            if (protectorSocket != null) {
                Os.shutdown(protectorSocket.getFileDescriptor(), android.system.OsConstants.SHUT_RDWR);
                protectorSocket.close();
            }
        } catch (ErrnoException | IOException gone) {
            // the process is going away
        }
    }

    // ---------------------------------------------------- what the app is told

    private void set(String newState, String preset, String words) {
        state = newState;
        using = preset;
        detail = words;
        Properties out = new Properties();
        out.setProperty("state", state);
        out.setProperty("preset", using);
        out.setProperty("detail", detail);
        for (String each : new String[]{"wifi", "mobile"}) {
            String best = saved.getString("best_" + each, null);
            out.setProperty(each, best == null ? "" : ByeDpiPlan.preset(best).name);
        }
        out.setProperty("at", String.valueOf(System.currentTimeMillis()));
        File file = new File(ByeDpi.folder(this), "status"), next = new File(ByeDpi.folder(this), "status.new");
        try (Writer to = new OutputStreamWriter(new FileOutputStream(next), StandardCharsets.UTF_8)) {
            out.store(to, null);
        } catch (IOException full) {
            return;
        }
        next.renameTo(file);
    }

    /** The log: states, preset names and timings. No addresses, no requests, nothing of the user's. */
    private void note(String line) {
        events.add(new SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + line);
        while (events.size() > 400) events.removeFirst();
        try {
            write(new File(ByeDpi.folder(this), "log.txt"), String.join("\n", events) + "\n");
        } catch (IOException full) {
            // the log is not worth failing for
        }
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}
