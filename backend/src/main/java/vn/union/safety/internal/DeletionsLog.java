package vn.union.safety.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import vn.union.config.UnionProperties;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeletionsLog {

    private final UnionProperties props;

    public synchronized void append(String line) {
        try {
            Path p = Path.of(props.getDeletionsLog());
            if (p.getParent() != null) {
                Files.createDirectories(p.getParent());
            }
            String clean = line.replaceAll("[\\r\\n]+", " ");
            Files.writeString(p, clean + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.error("Cannot write deletions.log", e);
            throw new IllegalStateException("deletions.log write failed", e);
        }
    }

    public void delete(String uid) {
        append("DELETE " + uid + " " + Instant.now());
    }

    public void ban(String uid, String googleSub, String reason) {
        String safeReason = reason == null ? "banned" : reason.replaceAll("[\\r\\n]+", " ").trim();
        append("BAN " + uid + " " + googleSub + " " + Instant.now() + " " + safeReason);
    }

    public void unban(String googleSub) {
        append("UNBAN " + googleSub + " " + Instant.now());
    }
}
