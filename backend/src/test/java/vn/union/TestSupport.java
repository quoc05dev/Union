package vn.union;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.UUID;

public final class TestSupport {

    private TestSupport() {
    }

    public static UUID user(JdbcTemplate jdbc, String sub, String gender, boolean blind) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into users (id, email, google_sub, consented_at, privacy_version) values (?, ?, ?, now(), '2026-12')",
                id, sub + "@test.union.vn", sub);
        jdbc.update("insert into profiles (user_id, display_name, birth_date, gender, school_id, campus_id, blind_mode) " +
                "values (?, ?, ?, ?, 1, 1, ?)", id, "Test " + sub.substring(0, Math.min(8, sub.length())), LocalDate.of(2000, 1, 1), gender, blind);
        jdbc.update("insert into profile_photos (id, user_id, original_key, blurred_key, position, status) " +
                "values (?, ?, ?, ?, 0, 'ACTIVE')", UUID.randomUUID(), id, "photos/" + id + "/x.jpg", "photos/" + id + "/x_blur.jpg");
        jdbc.update("insert into profile_modes (user_id, mode) values (?, 'DATE'), (?, 'BFF'), (?, 'STUDY')", id, id, id);
        return id;
    }
}
