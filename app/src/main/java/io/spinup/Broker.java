package io.spinup;

import java.security.KeyPair;
import java.security.SecureRandom;
import java.util.List;

/** Coordinates a run. It never decides authorization for real hardware. */
public final class Broker {
    public static final String LINUX = "Linux baseline";
    public static final String MODULE = "Module-isolated";
    public static final String SIMULATOR = "Simulator";

    public interface Status { void state(String state); }

    public static String limitations(String profile) {
        if (LINUX.equals(profile)) {
            return "Rootless container isolation with host-dependent security. Not available on this phone; use the spinup CLI on Linux.";
        }
        if (MODULE.equals(profile)) return "Planned hardware-isolated design. Not implemented.";
        return "SIMULATION. No hardware isolation. Nothing is executed. Approval on this screen is not a trusted approval path.";
    }

    /** Fails closed: only the simulator runs here, and nothing falls back to it. */
    public static String run(String profile, Workloads w, List<String> argv, Status status) throws Exception {
        status.state("created");
        if (!SIMULATOR.equals(profile)) {
            status.state("failed");
            throw new IllegalStateException(profile + " is not available. No fallback was attempted.");
        }
        try {
            status.state("awaiting approval");
            SimModule module = new SimModule(w);
            KeyPair approver = Protocol.newKey();
            module.enrol(approver.getPublic());
            long now = System.currentTimeMillis() / 1000;
            byte[] request = Protocol.request(module.runId, module.nonce, now, now + 60, w.id, argv);
            byte[] signature = Protocol.sign(approver, request);
            status.state("authorized");
            status.state("running");
            SimModule.Reply reply = module.execute(request, signature, argv, now);
            byte[] expected = SimModule.result(module.runId, Protocol.sha256(request), argv);
            if (!Protocol.verify(module.runKey(), expected, reply.signature)
                    || !java.util.Arrays.equals(expected, reply.body)) {
                throw new SecurityException("result could not be verified");
            }
            status.state("completed");
            return "Verified against the simulator's run key.\nSIMULATION: would run " + argv;
        } catch (Exception e) {
            status.state("failed");
            throw e;
        }
    }

    static byte[] random(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }
}
