package dev.bilal.headunit;

import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Runs on a desktop JVM: LocalAdb against a fake adbd, and the chip verdicts. See test/run.sh. */
public class SelfTest {
    static int fails;
    static void eq(String what, Object got, Object want) {
        boolean ok = String.valueOf(got).equals(String.valueOf(want));
        if (!ok) fails++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got=[" + got + "] want=[" + want + "]"));
    }

    /** The device side of the protocol, enough for shell: streams. */
    static class FakeAdbd implements Runnable {
        final ServerSocket ss; final boolean demandAuth;
        FakeAdbd(boolean demandAuth) throws Exception { ss = new ServerSocket(0); this.demandAuth = demandAuth; }
        static void send(OutputStream o, int cmd, int a0, int a1, byte[] d) throws Exception {
            int len = d == null ? 0 : d.length, sum = 0; for (int i = 0; i < len; i++) sum += d[i] & 0xff;
            ByteBuffer b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(cmd).putInt(a0).putInt(a1).putInt(len).putInt(sum).putInt(~cmd); if (len > 0) b.put(d);
            o.write(b.array()); o.flush();
        }
        static int[] head(DataInputStream in, byte[][] payload) throws Exception {
            byte[] h = new byte[24]; in.readFully(h); ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            int[] m = {b.getInt(), b.getInt(), b.getInt(), b.getInt(), b.getInt(), b.getInt()};
            payload[0] = new byte[m[3]]; in.readFully(payload[0]);
            int sum = 0; for (byte x : payload[0]) sum += x & 0xff;
            if (sum != m[4] || m[5] != ~m[0]) throw new Exception("client sent a bad checksum or magic");
            return m;
        }
        public void run() {
            try (Socket s = ss.accept()) {
                DataInputStream in = new DataInputStream(s.getInputStream()); OutputStream out = s.getOutputStream();
                byte[][] p = new byte[1][];
                int[] m = head(in, p);
                if (m[0] != LocalAdb.CNXN) throw new Exception("expected CNXN");
                if (demandAuth) { send(out, LocalAdb.AUTH, 1, 0, new byte[20]); return; }
                send(out, LocalAdb.CNXN, LocalAdb.VERSION, 4096, "device::\0".getBytes());
                int remote = 100;
                while (true) {
                    m = head(in, p);
                    if (m[0] != LocalAdb.OPEN) continue;
                    int local = m[1]; remote++;
                    String cmd = new String(p[0]).replace("\0", "").replace("shell:", "");
                    String reply = cmd.equals("id") ? "uid=2000(shell) gid=2000(shell)\r\n" : cmd.startsWith("echo ") ? cmd.substring(5) + "\n" : cmd.equals("true") ? "" : "sh: not found\n";
                    send(out, LocalAdb.OKAY, remote, local, null);
                    int half = reply.length() / 2;                     // two packets, to exercise the ack path
                    for (String part : new String[]{reply.substring(0, half), reply.substring(half)}) {
                        if (part.isEmpty()) continue;
                        send(out, LocalAdb.WRTE, remote, local, part.getBytes());
                        int[] ack = head(in, p);
                        if (ack[0] != LocalAdb.OKAY || ack[1] != local || ack[2] != remote) throw new Exception("bad ack");
                    }
                    send(out, LocalAdb.CLSE, remote, local, null);
                    head(in, p);                                        // client's CLSE
                }
            } catch (java.io.EOFException e) { } catch (Exception e) { System.out.println("FAIL fake adbd: " + e); fails++; }
        }
    }

    public static void main(String[] a) throws Exception {
        FakeAdbd d = new FakeAdbd(false); Thread t = new Thread(d); t.start();
        LocalAdb adb = LocalAdb.connect("127.0.0.1", d.ss.getLocalPort(), 3000);
        eq("shell id", adb.shell("id"), "uid=2000(shell) gid=2000(shell)");
        eq("second command on the same connection", adb.shell("echo settings 1"), "settings 1");
        eq("command with no output", adb.shell("true"), "");
        adb.close(); t.join(2000);

        FakeAdbd d2 = new FakeAdbd(true); new Thread(d2).start();
        String r; try { LocalAdb.connect("127.0.0.1", d2.ss.getLocalPort(), 3000); r = "connected"; } catch (LocalAdb.AuthRequired e) { r = "auth-required"; }
        eq("stops when the port asks for authorisation", r, "auth-required");

        String r3; try { LocalAdb.connect("127.0.0.1", 1, 800); r3 = "connected"; } catch (java.io.IOException e) { r3 = "unreachable"; }
        eq("closed port", r3, "unreachable");

        String hdr = "     0  1  2  3  4  5  6  7  8  9  a  b  c  d  e  f\n";
        eq("chip at 0x11, configured 17", Setup.chipVerdict(hdr + "10: -- 11\n", 17, false).status, Setup.OK);
        eq("chip at 0x10, configured 17 (needs root)", Setup.chipVerdict(hdr + "10: 10 --\n", 17, false).status, Setup.FAIL);
        eq("chip at 0x10, configured 16", Setup.chipVerdict(hdr + "10: 10 --\n", 16, false).status, Setup.OK);
        eq("chip asleep", Setup.chipVerdict(hdr + "10: -- --\n", 17, false).status, Setup.WARN);
        eq("answers once in three tries", Setup.chipVerdict(hdr + "10: -- --\n" + hdr + "10: -- 11\n" + hdr + "10: -- --\n", 17, false).status, Setup.OK);
        eq("no i2cdetect", Setup.chipVerdict("/system/bin/sh: i2cdetect: not found\n", 17, false).status, Setup.WARN);
        eq("both answer", Setup.chipVerdict(hdr + "10: 10 11\n", 17, false).status, Setup.WARN);
        eq("asleep, but seen at boot", Setup.chipVerdict(hdr + "10: -- --\n", 17, true).status, Setup.OK);
        eq("no i2cdetect, but seen at boot", Setup.chipVerdict("/system/bin/sh: i2cdetect: not found\n", 17, true).status, Setup.OK);
        eq("wrong address still refused even if seen at boot", Setup.chipVerdict(hdr + "10: 10 --\n", 17, true).status, Setup.FAIL);
        eq("an empty probe never fails the unit", Setup.chipVerdict(hdr + "10: -- --\n", 17, false).status == Setup.FAIL, false);
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
