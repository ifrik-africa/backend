package com.ifrik.document;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;

/**
 * Stockage brut des fichiers. Implémentation actuelle : disque local (volume Docker). Passer à un stockage S3
 * revient à écrire une autre implémentation, sans toucher au métier (ADR 0001).
 */
public interface FileStorage {

    record StoredObject(String key, Instant lastModified) {
    }

    void write(String key, byte[] content) throws IOException;

    InputStream read(String key) throws IOException;

    void delete(String key) throws IOException;

    List<StoredObject> list() throws IOException;
}
