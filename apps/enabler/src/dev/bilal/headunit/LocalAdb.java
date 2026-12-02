package dev.bilal.headunit;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * A minimal ADB client, just enough to run shell commands on the unit's own debug port.
 * Many aftermarket head units leave adbd listening on TCP 5555 with no key check (ro.adb.secure unset).
 * Connecting to it from 127.0.0.1 lets this app run the few shell commands a laptop would otherwise run.
 * If the unit asks for authentication we stop: this class never tries to get past it.
 */
final class LocalAdb implements Closeable {
    static final int CNXN = 0x4e584e43, OPEN = 0x4e45504f, OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257, AUTH = 0x48545541;
    static final int VERSION = 0x01000000, MAX_PAYLOAD = 4096;

    static final class AuthRequired extends IOException { AuthRequired() { super("the unit's debug port asks for authorisation"); } }

    private final Socket sock = new Socket();
    private DataInputStream in;
    private OutputStream out;
    private int nextId = 1;

    static LocalAdb connect(String host, int port, int timeoutMs) throws IOException {
        LocalAdb a = new LocalAdb();
        a.sock.connect(new InetSocketAddress(host, port), timeoutMs);
        a.sock.setSoTimeout(timeoutMs);
        a.in = new DataInputStream(a.sock.getInputStream());
        a.out = a.sock.getOutputStream();
        a.send(CNXN, VERSION, MAX_PAYLOAD, "host::\0".getBytes(StandardCharsets.UTF_8));
        Msg m = a.read();
        if (m.cmd == AUTH) { a.close(); throw new AuthRequired(); }
        if (m.cmd != CNXN) { a.close(); throw new IOException("unexpected reply from the debug port"); }
        return a;
    }

    /** Runs one shell command and returns everything it printed. */
    String shell(String command) throws IOException {
        int local = nextId++;
        send(OPEN, local, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int remote = 0;
        while (true) {
            Msg m = read();
            if (m.arg1 != local && m.cmd != CLSE) continue;          // not our stream
            if (m.cmd == OKAY) { remote = m.arg0; }
            else if (m.cmd == WRTE) { remote = m.arg0; buf.write(m.data, 0, m.data.length); send(OKAY, local, remote, null); }
            else if (m.cmd == CLSE) { if (m.arg0 != 0) send(CLSE, local, m.arg0, null); break; }
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8).replace("\r", "").trim();
    }

    private static final class Msg { int cmd, arg0, arg1; byte[] data; }

    private void send(int cmd, int arg0, int arg1, byte[] data) throws IOException {
        int len = data == null ? 0 : data.length, sum = 0;
        for (int i = 0; i < len; i++) sum += data[i] & 0xff;
        ByteBuffer b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(arg0).putInt(arg1).putInt(len).putInt(sum).putInt(~cmd);
        if (len > 0) b.put(data);
        out.write(b.array()); out.flush();
    }

    private Msg read() throws IOException {
        byte[] h = new byte[24];
        in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        Msg m = new Msg();
        m.cmd = b.getInt(); m.arg0 = b.getInt(); m.arg1 = b.getInt();
        int len = b.getInt();
        if (len < 0 || len > 1 << 20) throw new IOException("bad packet");
        m.data = new byte[len];
        in.readFully(m.data);
        return m;
    }

    @Override public void close() { try { sock.close(); } catch (IOException e) { } }
}
