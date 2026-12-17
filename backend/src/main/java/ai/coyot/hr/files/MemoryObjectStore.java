package ai.coyot.hr.files;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps files in memory. For tests and for running without a file service. */
public class MemoryObjectStore implements ObjectStore {

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();

    @Override
    public void put(String key, byte[] content, String contentType) {
        files.put(key, content.clone());
    }

    @Override
    public Optional<byte[]> get(String key) {
        return Optional.ofNullable(files.get(key)).map(byte[]::clone);
    }

    @Override
    public void delete(String key) {
        files.remove(key);
    }

    public int count() {
        return files.size();
    }
}
