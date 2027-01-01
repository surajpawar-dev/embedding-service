package com.suraj.groundly.embedding.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.support.StubServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Embeds text as a hashed bag of words, so texts that share words end up close together. Good
 * enough to test search ranking without a model.
 */
final class FakeEmbeddings {

    static final int DIMENSION = 768;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FakeEmbeddings() {}

    static StubServer.Reply reply(StubServer.Call call) {
        try {
            JsonNode input = MAPPER.readTree(call.body()).get("input");
            List<double[]> vectors = new ArrayList<>();
            if (input.isArray()) {
                input.forEach(text -> vectors.add(embed(text.asText())));
            } else {
                vectors.add(embed(input.asText()));
            }
            return StubServer.Reply.json(MAPPER.writeValueAsString(Map.of("embeddings", vectors)));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static double[] embed(String text) {
        double[] vector = new double[DIMENSION];
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (word.isEmpty()) {
                continue;
            }
            long hash = hash(word);
            vector[(int) Math.floorMod(hash, DIMENSION)] += 1.0;
            vector[(int) Math.floorMod(hash >>> 12, DIMENSION)] += 0.5;
        }
        double norm = 0;
        for (double value : vector) {
            norm += value * value;
        }
        norm = norm == 0 ? 1 : Math.sqrt(norm);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
        return vector;
    }

    private static long hash(String word) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("MD5").digest(word.getBytes(StandardCharsets.UTF_8));
            long value = 0;
            for (int i = 0; i < 8; i++) {
                value = (value << 8) | (digest[i] & 0xff);
            }
            return value;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
