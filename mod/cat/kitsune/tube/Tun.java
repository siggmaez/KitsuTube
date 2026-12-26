/*
 * KitsuTube (GPL-3.0). The names hev-socks5-tunnel (MIT, (c) hev) registers its
 * native methods under; native/build.sh builds it with this class's name.
 */
package cat.kitsune.tube;

final class Tun {

    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    private Tun() {
    }

    static native boolean TProxyStartService(String config, int fd);

    static native boolean TProxyStopService();

    static native boolean TProxyIsRunning();

    /** Packets sent, bytes sent, packets received, bytes received. */
    static native long[] TProxyGetStats();
}
