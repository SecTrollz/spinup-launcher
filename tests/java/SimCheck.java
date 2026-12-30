package io.spinup;

import java.security.KeyPair;
import java.util.List;

/** Test access to the package-private simulator. */
public final class SimCheck {
    public static void stale(Workloads w, List<String> argv) throws Exception {
        SimModule m = new SimModule(w);
        KeyPair k = Protocol.newKey();
        m.enrol(k.getPublic());
        long past = System.currentTimeMillis() / 1000 - 3600;
        byte[] q = Protocol.request(m.runId, m.nonce, past, past + 60, w.id, argv);
        m.execute(q, Protocol.sign(k, q), argv, past);
    }
}
