package vn.union.media.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.config.UnionProperties;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class LocalStorage implements Storage {

    private final UnionProperties props;

    private Path root() {
        return Path.of(props.getStorage().getLocalDir());
    }

    private Path resolve(String key) {
        if (!key.matches("[A-Za-z0-9/_.-]+") || key.contains("..")) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid object key");
        }
        return root().resolve(key);
    }

    @Override
    public Optional<Meta> head(String key) {
        Path p = resolve(key);
        if (!Files.exists(p)) {
            return Optional.empty();
        }
        try {
            Path mime = Path.of(p + ".mime");
            String type = Files.exists(mime) ? Files.readString(mime).trim() : Files.probeContentType(p);
            return Optional.of(new Meta(Files.size(p), type != null ? type : "application/octet-stream"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public byte[] get(String key) {
        try {
            return Files.readAllBytes(resolve(key));
        } catch (IOException e) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Object not found");
        }
    }

    @Override
    public void put(String key, byte[] data, String contentType) {
        try {
            Path p = resolve(key);
            Files.createDirectories(p.getParent());
            Files.write(p, data);
            Files.writeString(Path.of(p + ".mime"), contentType != null ? contentType : "application/octet-stream");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
            Files.deleteIfExists(Path.of(resolve(key) + ".mime"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void deletePrefix(String prefix) {
        Path dir = resolve(prefix);
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String presignPut(String key, String contentType, long contentLength, Duration ttl) {
        return signedUrl(key, "PUT", ttl);
    }

    @Override
    public String presignGet(String key, Duration ttl) {
        return signedUrl(key, "GET", ttl);
    }

    public String signedUrl(String key, String method, Duration ttl) {
        long exp = Instant.now().plus(ttl).getEpochSecond();
        return props.getStorage().getPublicBase() + "/media/files/" + key
                + "?exp=" + exp + "&sig=" + sign(key, method, exp);
    }

    public boolean verify(String key, String method, long exp, String sig) {
        return Instant.now().getEpochSecond() <= exp && sign(key, method, exp).equals(sig);
    }

    private String sign(String key, String method, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((method + "\n" + key + "\n" + exp)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
