/*
 * KitsuTube (GPL-3.0). TLS over a plain socket by hand (SSLEngine), so that the first
 * message of the handshake can be sent in pieces: a filter that reads the server name out
 * of it does not see the name whole.
 */
package cat.kitsune.tube;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;

final class Tls {

    private final Socket socket;
    private final SSLEngine engine;
    private final InputStream raw;
    private final OutputStream rawOut;
    private final Object writing = new Object();
    private final Object reading = new Object();
    private ByteBuffer net;
    private ByteBuffer app;
    private boolean first = true;
    private final int way;

    private Tls(Socket socket, String host, int way) throws IOException {
        this.socket = socket;
        this.way = way;
        raw = socket.getInputStream();
        rawOut = socket.getOutputStream();
        try {
            engine = SSLContext.getDefault().createSSLEngine(host, 443);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
        engine.setUseClientMode(true);
        SSLParameters parameters = engine.getSSLParameters();
        parameters.setServerNames(Collections.singletonList(new SNIHostName(host)));
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        engine.setSSLParameters(parameters);
        int size = engine.getSession().getPacketBufferSize();
        net = ByteBuffer.allocate(size * 2);
        net.flip();
        app = ByteBuffer.allocate(engine.getSession().getApplicationBufferSize() * 2);
        app.flip();
    }

    /** Connects the handshake; the first flight goes out the way {@code way} says (see Dpi.pieces). */
    static Tls open(Socket socket, String host, int way) throws IOException {
        Tls tls = new Tls(socket, host, way);
        tls.engine.beginHandshake();
        tls.handshake();
        return tls;
    }

    private void send(ByteBuffer out) throws IOException {
        byte[] bytes = new byte[out.remaining()];
        out.get(bytes);
        if (first) {
            first = false;
            for (byte[] piece : Dpi.pieces(bytes, way)) {
                rawOut.write(piece);
                rawOut.flush();
                Dpi.pause(12);
            }
        } else {
            rawOut.write(bytes);
            rawOut.flush();
        }
    }

    private void handshake() throws IOException {
        ByteBuffer none = ByteBuffer.allocate(0);
        while (true) {
            SSLEngineResult.HandshakeStatus status = engine.getHandshakeStatus();
            if (status == SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                synchronized (writing) {
                    ByteBuffer out = ByteBuffer.allocate(engine.getSession().getPacketBufferSize());
                    engine.wrap(none, out);
                    out.flip();
                    send(out);
                }
            } else if (status == SSLEngineResult.HandshakeStatus.NEED_UNWRAP) {
                synchronized (reading) {
                    unwrapSome();
                }
            } else if (status == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                Runnable task;
                while ((task = engine.getDelegatedTask()) != null) task.run();
            } else {
                return;
            }
        }
    }

    /** Reads from the socket if there is nothing left to decrypt, then decrypts what there is. */
    private void unwrapSome() throws IOException {
        if (!net.hasRemaining()) {
            net.clear();
            int n = raw.read(net.array(), 0, net.capacity());
            if (n < 0) throw new IOException("closed");
            net.limit(n);
        }
        while (true) {
            app.compact();
            SSLEngineResult result;
            try {
                result = engine.unwrap(net, app);
            } finally {
                app.flip();
            }
            switch (result.getStatus()) {
                case BUFFER_UNDERFLOW: {
                    net.compact();
                    int n = raw.read(net.array(), net.position(), net.remaining());
                    if (n < 0) throw new IOException("closed");
                    net.limit(net.position() + n);
                    net.position(0);
                    continue;
                }
                case CLOSED:
                    throw new IOException("closed");
                case BUFFER_OVERFLOW:
                    throw new SSLException("buffer");
                default:
                    return;
            }
        }
    }

    int read(byte[] into, int from, int length) throws IOException {
        synchronized (reading) {
            while (!app.hasRemaining()) {
                unwrapSome();
                if (engine.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                    handshake();
                }
            }
            int n = Math.min(length, app.remaining());
            app.get(into, from, n);
            return n;
        }
    }

    void write(byte[] data, int from, int length) throws IOException {
        synchronized (writing) {
            ByteBuffer in = ByteBuffer.wrap(data, from, length);
            while (in.hasRemaining()) {
                ByteBuffer out = ByteBuffer.allocate(engine.getSession().getPacketBufferSize());
                engine.wrap(in, out);
                out.flip();
                send(out);
            }
        }
    }

    InputStream input() {
        return new InputStream() {
            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return Tls.this.read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                return Tls.this.read(b, off, len);
            }
        };
    }

    OutputStream output() {
        return new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                Tls.this.write(new byte[]{(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                Tls.this.write(b, off, len);
            }
        };
    }

    void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // going away anyway
        }
    }
}
