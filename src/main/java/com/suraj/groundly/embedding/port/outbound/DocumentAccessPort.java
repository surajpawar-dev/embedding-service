package com.suraj.groundly.embedding.port.outbound;

import java.util.List;
import java.util.UUID;

/** Asks which documents a person may read, so a search can include those shared with them. */
public interface DocumentAccessPort {

    /**
     * The documents among these that the person whose token this is may read.
     *
     * @param documentIds the documents a search was asked to look in
     * @param personToken the person's own bearer token, so the answer is about them
     * @return the readable documents, or an empty list when the answer is not available
     */
    List<UUID> readableDocuments(List<UUID> documentIds, String personToken);
}
