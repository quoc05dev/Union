package vn.union.media.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import vn.union.TestSupport;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class CanSeeOriginalTests {

    @Autowired
    MediaService media;
    @Autowired
    JdbcTemplate jdbc;

    private UUID match(UUID a, UUID b, String status, boolean revealed) {
        UUID ua = a.toString().compareTo(b.toString()) < 0 ? a : b;
        UUID ub = a.toString().compareTo(b.toString()) < 0 ? b : a;
        UUID id = UUID.randomUUID();
        jdbc.update("insert into matches (id, user_a, user_b, mode, source, status, revealed_at) " +
                "values (?, ?, ?, 'DATE', 'SWIPE', ?, ?)", id, ua, ub, status,
                revealed ? java.sql.Timestamp.from(java.time.Instant.now()) : null);
        return id;
    }

    @Test
    void allCombinations() {
        UUID owner = TestSupport.user(jdbc, "blind-" + UUID.randomUUID(), "FEMALE", true);
        UUID viewer = TestSupport.user(jdbc, "viewer-" + UUID.randomUUID(), "MALE", false);

        assertThat(media.canSeeOriginal(owner, owner)).isTrue();
        assertThat(media.canSeeOriginal(null, owner)).isFalse();
        assertThat(media.canSeeOriginal(viewer, owner)).isFalse();

        UUID m = match(viewer, owner, "ACTIVE", false);
        assertThat(media.canSeeOriginal(viewer, owner)).isFalse();

        jdbc.update("update matches set revealed_at = now() where id = ?", m);
        assertThat(media.canSeeOriginal(viewer, owner)).isTrue();

        jdbc.update("update matches set status = 'UNMATCHED' where id = ?", m);
        assertThat(media.canSeeOriginal(viewer, owner)).isFalse();

        jdbc.update("update profiles set blind_mode = false where user_id = ?", owner);
        assertThat(media.canSeeOriginal(viewer, owner)).isTrue();
    }

    @Test
    void signedUrlNeverLeaksOriginalWhenBlind() {
        UUID owner = TestSupport.user(jdbc, "leak-" + UUID.randomUUID(), "FEMALE", true);
        UUID viewer = TestSupport.user(jdbc, "leakv-" + UUID.randomUUID(), "MALE", false);
        String url = media.signedPhotoUrl(viewer, owner, "photos/" + owner + "/orig.jpg", "photos/" + owner + "/blur.jpg");
        assertThat(url).contains("blur.jpg").doesNotContain("orig.jpg");
        String own = media.signedPhotoUrl(owner, owner, "photos/" + owner + "/orig.jpg", "photos/" + owner + "/blur.jpg");
        assertThat(own).contains("orig.jpg");
    }
}
