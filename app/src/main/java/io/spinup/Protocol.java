package io.spinup;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.List;

/** Protocol v1 encoding. Must match src/auth.rs byte for byte. */
public final class Protocol {
    private Protocol() {}

    static void put(ByteArrayOutputStream o, byte[] f) throws IOException {
        o.write(ByteBuffer.allocate(4).putInt(f.length).array());
        o.write(f);
    }

    static byte[] u32(int v) { return ByteBuffer.allocate(4).putInt(v).array(); }
    static byte[] u64(long v) { return ByteBuffer.allocate(8).putLong(v).array(); }
    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    public static byte[] request(byte[] runId, byte[] nonce, long issuedAt, long expiresAt,
            String workload, List<String> argv) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        put(o, utf8("spinup/request/v1"));
        put(o, u32(1));
        put(o, runId);
        put(o, nonce);
        put(o, u64(issuedAt));
        put(o, u64(expiresAt));
        put(o, utf8(workload));
        put(o, utf8(argv.get(0)));
        put(o, u32(argv.size() - 1));
        for (String a : argv.subList(1, argv.size())) put(o, utf8(a));
        return o.toByteArray();
    }

    public static byte[] sha256(byte[] data) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }

    public static KeyPair newKey() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    public static byte[] sign(KeyPair k, byte[] message) throws GeneralSecurityException {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(k.getPrivate());
        s.update(message);
        return s.sign();
    }

    public static boolean verify(PublicKey k, byte[] message, byte[] sig) throws GeneralSecurityException {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(k);
        s.update(message);
        return s.verify(sig);
    }
}
