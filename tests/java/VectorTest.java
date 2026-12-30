import io.spinup.Broker;
import io.spinup.Protocol;
import io.spinup.SimCheck;
import io.spinup.Workloads;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** Host JVM test: encoding matches Rust, the simulator round-trips, other profiles fail closed. */
public class VectorTest {
    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x & 255));
        return s.toString();
    }

    public static void main(String[] args) throws Exception {
        byte[] run = new byte[16], nonce = new byte[32];
        Arrays.fill(run, (byte) 1);
        Arrays.fill(nonce, (byte) 2);
        byte[] q = Protocol.request(run, nonce, 1000, 1060, "w", Arrays.asList("echo", "hi"));
        String want = new String(Files.readAllBytes(Paths.get("tests/vectors/request.sha256")), StandardCharsets.UTF_8).trim();
        if (!hex(Protocol.sha256(q)).equals(want)) throw new AssertionError("encoding differs from Rust: " + hex(Protocol.sha256(q)));

        Workloads w = Workloads.parse(new String(Files.readAllBytes(Paths.get("app/src/main/assets/workloads.conf")), StandardCharsets.UTF_8)).get(0);
        Broker.Status quiet = new Broker.Status() { public void state(String s) {} };
        Broker.run(Broker.SIMULATOR, w, Arrays.asList("echo", "hello"), quiet);
        for (String[] bad : new String[][] {{Broker.LINUX, "hello"}, {Broker.MODULE, "hello"}, {Broker.SIMULATOR, "nope"}}) {
            try {
                Broker.run(bad[0], w, Arrays.asList("echo", bad[1]), quiet);
                throw new AssertionError("should have failed: " + bad[0]);
            } catch (IllegalStateException | SecurityException expected) {
            }
        }
        try { // an expired request must be refused
            SimCheck.stale(w, Arrays.asList("echo", "hello"));
            throw new AssertionError("expired request accepted");
        } catch (SecurityException expected) {
        }
        String key = new String(new char[43]).replace('\0', 'A') + "=";
        String conf = io.spinup.TunnelConfig.build(key, key, "vpn.example.com:51820", "1.1.1.1", Arrays.asList("a.b"));
        if (!conf.contains("IncludedApplications = a.b\n")) throw new AssertionError(conf);
        for (String bad : new String[] {"host", "host:1\nAllowedIPs = 10.0.0.0/8", ""}) {
            try {
                io.spinup.TunnelConfig.build(key, key, bad, "1.1.1.1", Arrays.<String>asList());
                throw new AssertionError("accepted " + bad);
            } catch (IllegalArgumentException expected) {
            }
        }
        if (args.length > 0) { // regenerate the cross-language signature vector
            java.security.KeyPair k = Protocol.newKey();
            byte[] spki = k.getPublic().getEncoded();
            String out = hex(Arrays.copyOfRange(spki, spki.length - 65, spki.length)) + "\n" + hex(Protocol.sign(k, q)) + "\n";
            Files.write(Paths.get(args[0]), out.getBytes(StandardCharsets.UTF_8));
        }
        System.out.println("java tests passed");
    }
}
