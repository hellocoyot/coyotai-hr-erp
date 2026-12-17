package ai.coyot.hr.files;

import java.util.Optional;

/** Where file bytes are kept. The real one talks to an S3-compatible service; tests use memory. */
public interface ObjectStore {

    void put(String key, byte[] content, String contentType);

    Optional<byte[]> get(String key);

    void delete(String key);
}
