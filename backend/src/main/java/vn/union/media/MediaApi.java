package vn.union.media;

import java.util.UUID;

public interface MediaApi {

    PresignResult presign(UUID uid, String purpose, String contentType, long contentLength);

    PhotoKeys processProfilePhoto(UUID uid, String tmpKey);

    String processPostMedia(UUID uid, UUID postId, String tmpKey);

    String signedPhotoUrl(UUID viewer, UUID owner, String originalKey, String blurredKey);

    String signedUrl(String key);

    void deleteUserObjects(UUID uid);

    void deleteObject(String key);

    record PresignResult(String url, String tmpKey) {
    }

    record PhotoKeys(String originalKey, String blurredKey) {
    }
}
