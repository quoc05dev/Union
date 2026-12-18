package vn.union.media.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.union.common.ApiResponse;
import vn.union.common.CurrentUser;
import vn.union.media.MediaApi;

@RestController
@RequestMapping("/media")
@RequiredArgsConstructor
public class MediaController {

    private final MediaApi media;

    public record PresignRequest(@NotBlank String purpose, @NotBlank String contentType, @Positive long contentLength) {
    }

    @PostMapping("/presign")
    public ApiResponse<MediaApi.PresignResult> presign(@Valid @RequestBody PresignRequest req) {
        return ApiResponse.ok(media.presign(CurrentUser.id(), req.purpose(), req.contentType(), req.contentLength()));
    }
}
