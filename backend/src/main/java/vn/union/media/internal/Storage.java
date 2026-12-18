package vn.union.media.internal;

import java.time.Duration;
import java.util.Optional;

public interface Storage {

    Optional<Meta> head(String key);

    byte[] get(String key);

    void put(String key, byte[] data, String contentType);

    void delete(String key);

    void deletePrefix(String prefix);

    String presignPut(String key, String contentType, long contentLength, Duration ttl);

    String presignGet(String key, Duration ttl);

    record Meta(long size, String contentType) {
    }
}
