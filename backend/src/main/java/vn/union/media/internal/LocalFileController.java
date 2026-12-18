package vn.union.media.internal;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;

@RestController
@RequestMapping("/media/files")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "union.storage.mode", havingValue = "local", matchIfMissing = true)
public class LocalFileController {

    private static final long MAX_BYTES = 8L * 1024 * 1024;

    private final LocalStorage local;
    private final Storage storage;

    public LocalFileController(@org.springframework.beans.factory.annotation.Qualifier("localStorage") LocalStorage local,
                               Storage storage) {
        this.local = local;
        this.storage = storage;
    }

    @PutMapping("/**")
    public ResponseEntity<Void> upload(HttpServletRequest req, @RequestParam long exp, @RequestParam String sig,
                                       @RequestBody byte[] body) {
        String key = key(req);
        if (!local.verify(key, "PUT", exp, sig)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Bad signature");
        }
        if (body.length > MAX_BYTES) {
            throw AppException.of(ErrorCode.PAYLOAD_TOO_LARGE, "Max 8MB");
        }
        String type = req.getContentType();
        storage.put(key, body, type != null ? type : "application/octet-stream");
        return ResponseEntity.ok().build();
    }

    @GetMapping("/**")
    public ResponseEntity<byte[]> download(HttpServletRequest req, @RequestParam long exp, @RequestParam String sig) {
        String key = key(req);
        if (!local.verify(key, "GET", exp, sig)) {
            throw AppException.of(ErrorCode.FORBIDDEN, "Bad signature");
        }
        Storage.Meta meta = storage.head(key)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "Object not found"));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(meta.contentType())).body(storage.get(key));
    }

    private String key(HttpServletRequest req) {
        String path = req.getRequestURI();
        int i = path.indexOf("/media/files/");
        return path.substring(i + "/media/files/".length());
    }
}
