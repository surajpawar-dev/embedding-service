package com.suraj.groundly.embedding.adapter.outbound.cache;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

/** Turns embeddings into compact strings for the cache and names the cache key of a question. */
final class EmbeddingCodec {

    private static final String DIGEST = "SHA-256";

    private EmbeddingCodec() {}

    static String encode(float[] embedding) {
        ByteBuffer buffer =
                ByteBuffer.allocate(embedding.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.asFloatBuffer().put(embedding);
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    static float[] decode(String value) {
        ByteBuffer buffer =
                ByteBuffer.wrap(Base64.getDecoder().decode(value)).order(ByteOrder.LITTLE_ENDIAN);
        float[] embedding = new float[buffer.remaining() / Float.BYTES];
        buffer.asFloatBuffer().get(embedding);
        return embedding;
    }

    /** The question is hashed so the key never holds what the person asked. */
    static String key(String prefix, String model, String query) {
        try {
            byte[] hash =
                    MessageDigest.getInstance(DIGEST)
                            .digest(query.strip().getBytes(StandardCharsets.UTF_8));
            return prefix + model + ":" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(DIGEST + " is not available", exception);
        }
    }
}
