package io.spinup;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.List;

/** SIMULATOR ONLY. Runs inside the app, executes nothing, isolates nothing. */
final class SimModule {
    static final class Reply {
        final byte[] body, signature;
        Reply(byte[] body, byte[] signature) { this.body = body; this.signature = signature; }
    }

    final byte[] runId = Broker.random(16);
    final byte[] nonce = Broker.random(32);
    private final Workloads workload;
    private final KeyPair key;
    private PublicKey approver;
    private boolean used;

    SimModule(Workloads workload) throws GeneralSecurityException {
        this.workload = workload;
        this.key = Protocol.newKey();
    }

    void enrol(PublicKey k) { approver = k; }
    PublicKey runKey() { return key.getPublic(); }

    Reply execute(byte[] request, byte[] sig, List<String> argv, long now)
            throws GeneralSecurityException, IOException {
        long clock = System.currentTimeMillis() / 1000;
        if (now > clock + 30 || clock >= now + 60) throw new SecurityException("request is stale or not yet valid");
        if (used || approver == null || !Protocol.verify(approver, request, sig)) {
            throw new SecurityException("authorization rejected");
        }
        byte[] expected = Protocol.request(runId, nonce, now, now + 60, workload.id, argv);
        if (!Arrays.equals(expected, request)) throw new SecurityException("request mismatch");
        if (!workload.allow.contains(argv)) throw new SecurityException("command is not allowed by policy");
        used = true;
        byte[] body = result(runId, Protocol.sha256(request), argv);
        return new Reply(body, Protocol.sign(key, body));
    }

    static byte[] result(byte[] runId, byte[] requestHash, List<String> argv) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Protocol.put(o, Protocol.utf8("spinup/result/v1"));
        Protocol.put(o, runId);
        Protocol.put(o, requestHash);
        Protocol.put(o, Protocol.u32(0));
        Protocol.put(o, Protocol.utf8("SIMULATION: would run " + argv));
        return o.toByteArray();
    }
}
