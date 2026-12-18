package vn.union.media.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.media.MediaApi;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService implements MediaApi {

    private static final long MAX_BYTES = 8L * 1024 * 1024;
    private static final int MAX_EDGE = 8000;
    private static final long MAX_PIXELS = 25_000_000L;
    private static final Semaphore DECODE_LIMIT = new Semaphore(2);
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final Storage storage;
    private final JdbcTemplate jdbc;

    @Override
    public PresignResult presign(UUID uid, String purpose, String contentType, long contentLength) {
        if (!Set.of("PROFILE_PHOTO", "POST_MEDIA").contains(purpose)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid purpose");
        }
        if (contentType == null || !ALLOWED_TYPES.contains(contentType)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Only jpeg/png/webp allowed");
        }
        if (contentLength <= 0 || contentLength > MAX_BYTES) {
            throw AppException.of(ErrorCode.PAYLOAD_TOO_LARGE, "Max 8MB");
        }
        String key = "tmp/" + uid + "/" + UUID.randomUUID();
        return new PresignResult(storage.presignPut(key, contentType, contentLength, Duration.ofMinutes(5)), key);
    }

    @Override
    public PhotoKeys processProfilePhoto(UUID uid, String tmpKey) {
        BufferedImage img = loadAndDecode(uid, tmpKey);
        String id = UUID.randomUUID().toString();
        String originalKey = "photos/" + uid + "/" + id + ".jpg";
        String blurredKey = "photos/" + uid + "/" + id + "_blur.jpg";
        try {
            storage.put(originalKey, resizeJpeg(img, 1080), "image/jpeg");
            storage.put(blurredKey, blurJpeg(img), "image/jpeg");
        } catch (Exception e) {
            throw AppException.of(ErrorCode.INTERNAL, "Image processing failed");
        }
        storage.delete(tmpKey);
        return new PhotoKeys(originalKey, blurredKey);
    }

    @Override
    public String processPostMedia(UUID uid, UUID postId, String tmpKey) {
        BufferedImage img = loadAndDecode(uid, tmpKey);
        String key = "posts/" + uid + "/" + postId + "/" + UUID.randomUUID() + ".jpg";
        try {
            storage.put(key, resizeJpeg(img, 1080), "image/jpeg");
        } catch (Exception e) {
            throw AppException.of(ErrorCode.INTERNAL, "Image processing failed");
        }
        storage.delete(tmpKey);
        return key;
    }

    private BufferedImage loadAndDecode(UUID uid, String tmpKey) {
        if (tmpKey == null || !tmpKey.startsWith("tmp/" + uid + "/")) {
            throw AppException.of(ErrorCode.FORBIDDEN, "tmpKey does not belong to you");
        }
        Storage.Meta meta = storage.head(tmpKey)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "Upload not found"));
        if (meta.size() > MAX_BYTES || meta.contentType() == null
                || !ALLOWED_TYPES.contains(meta.contentType().split(";")[0].trim())) {
            storage.delete(tmpKey);
            throw AppException.of(ErrorCode.PAYLOAD_TOO_LARGE, "File too large or wrong type");
        }
        byte[] raw = storage.get(tmpKey);
        boolean acquired;
        try {
            acquired = DECODE_LIMIT.tryAcquire(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw AppException.of(ErrorCode.SERVICE_UNAVAILABLE, "Busy");
        }
        if (!acquired) {
            throw AppException.of(ErrorCode.SERVICE_UNAVAILABLE, "Image pipeline busy, retry later");
        }
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "Not a readable image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w > MAX_EDGE || h > MAX_EDGE || (long) w * h > MAX_PIXELS) {
                    throw AppException.of(ErrorCode.BAD_REQUEST, "Image dimensions too large");
                }
                int factor = Math.max(1, Math.max(w, h) / 2160);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(factor, factor, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Corrupt image");
        } finally {
            DECODE_LIMIT.release();
        }
    }

    private byte[] resizeJpeg(BufferedImage img, int maxEdge) throws Exception {
        BufferedImage scaled = Thumbnails.of(img).size(maxEdge, maxEdge).keepAspectRatio(true).asBufferedImage();
        return jpegBytes(scaled);
    }

    private byte[] blurJpeg(BufferedImage img) throws Exception {
        BufferedImage tiny = Thumbnails.of(img).size(32, 32).keepAspectRatio(true).asBufferedImage();
        float[] kernel = new float[25];
        java.util.Arrays.fill(kernel, 1f / 25);
        BufferedImage blurred = new ConvolveOp(new Kernel(5, 5, kernel), ConvolveOp.EDGE_NO_OP, null)
                .filter(tiny, null);
        return jpegBytes(blurred);
    }

    private byte[] jpegBytes(BufferedImage img) throws Exception {
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.createGraphics().drawImage(img, 0, 0, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(rgb, "jpg", out);
        return out.toByteArray();
    }

    @Override
    public String signedPhotoUrl(UUID viewer, UUID owner, String originalKey, String blurredKey) {
        return storage.presignGet(canSeeOriginal(viewer, owner) ? originalKey : blurredKey, Duration.ofHours(1));
    }

    public boolean canSeeOriginal(UUID viewer, UUID owner) {
        if (viewer != null && viewer.equals(owner)) {
            return true;
        }
        if (viewer == null) {
            return false;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select coalesce((select not p.blind_mode from profiles p where p.user_id = ?), false) " +
                        "or exists(select 1 from matches m where m.status = 'ACTIVE' and m.revealed_at is not null " +
                        "and ((m.user_a = ? and m.user_b = ?) or (m.user_a = ? and m.user_b = ?)))",
                Boolean.class, owner, viewer, owner, owner, viewer));
    }

    @Override
    public String signedUrl(String key) {
        return storage.presignGet(key, Duration.ofHours(1));
    }

    @Override
    public void deleteUserObjects(UUID uid) {
        storage.deletePrefix("photos/" + uid + "/");
        storage.deletePrefix("posts/" + uid + "/");
    }

    @Override
    public void deleteObject(String key) {
        storage.delete(key);
    }
}
