package vn.union.profile.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;
import vn.union.media.MediaApi;
import vn.union.safety.SafetyApi;

import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER");
    private static final Set<String> MODES = Set.of("DATE", "BFF", "STUDY");

    private final ProfileRepository profiles;
    private final ProfilePhotoRepository photos;
    private final JdbcTemplate jdbc;
    private final MediaApi media;
    private final SafetyApi safety;

    public record ProfileRequest(String displayName, LocalDate birthDate, String gender, String campusCode,
                                 Short facultyId, String cohort, String bio, Boolean blindMode, Boolean crushDiscoverable) {
    }

    public record ModeRequest(Boolean isActive, List<String> interestedIn, Integer ageMin, Integer ageMax,
                              List<Short> campusFilter, Boolean verifiedOnly) {
    }

    @Transactional
    public Map<String, Object> updateMe(UUID uid, ProfileRequest req) {
        if (req.displayName() == null || req.displayName().isBlank() || req.displayName().length() > 50) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "displayName 1-50 chars");
        }
        if (req.birthDate() == null || req.birthDate().plusYears(18).isAfter(LocalDate.now())) {
            throw AppException.of(ErrorCode.UNDERAGE, "Must be at least 18 years old");
        }
        if (req.gender() == null || !GENDERS.contains(req.gender())) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid gender");
        }
        Short campusId = null;
        if (req.campusCode() != null) {
            List<Short> ids = jdbc.queryForList("select id from campuses where code = ? and school_id = 1", Short.class, req.campusCode());
            if (ids.isEmpty()) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid campus");
            }
            campusId = ids.get(0);
        }
        Profile p = profiles.findById(uid).orElseGet(() -> {
            Profile n = new Profile();
            n.setUserId(uid);
            n.setSchoolId((short) 1);
            n.setTrustScore((short) 100);
            n.setCrushDiscoverable(true);
            return n;
        });
        p.setDisplayName(req.displayName());
        p.setBirthDate(req.birthDate());
        p.setGender(req.gender());
        p.setCampusId(campusId);
        p.setFacultyId(req.facultyId());
        p.setCohort(req.cohort());
        p.setBio(req.bio() != null && req.bio().length() > 500 ? req.bio().substring(0, 500) : req.bio());
        if (req.blindMode() != null) {
            p.setBlindMode(req.blindMode());
        }
        if (req.crushDiscoverable() != null) {
            p.setCrushDiscoverable(req.crushDiscoverable());
        }
        p.setLastActiveAt(Instant.now());
        profiles.save(p);
        jdbc.update("update users set inactivity_notice_at = null where id = ? and inactivity_notice_at is not null", uid);
        return getMe(uid);
    }

    public Map<String, Object> getMe(UUID uid) {
        Profile p = profiles.findById(uid)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "Profile not created yet"));
        Map<String, Object> out = baseView(p);
        out.put("birthDate", p.getBirthDate());
        out.put("photos", photoViews(uid, uid));
        out.put("modes", modeViews(uid));
        out.put("interests", interestIds(uid));
        return out;
    }

    public Map<String, Object> getUser(UUID viewer, UUID target) {
        if (viewer.equals(target)) {
            return getMe(target);
        }
        Integer active = jdbc.queryForObject("select count(*) from users where id = ? and status = 'ACTIVE'", Integer.class, target);
        if (active == null || active == 0 || safety.blockedBetween(viewer, target)) {
            throw AppException.of(ErrorCode.NOT_FOUND, "User not found");
        }
        Profile p = profiles.findById(target)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "User not found"));
        Map<String, Object> out = baseView(p);
        out.put("age", Period.between(p.getBirthDate(), LocalDate.now()).getYears());
        out.put("photos", photoViews(viewer, target));
        out.put("interests", interestIds(target));
        return out;
    }

    private Map<String, Object> baseView(Profile p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("userId", p.getUserId());
        out.put("displayName", p.getDisplayName());
        out.put("gender", p.getGender());
        out.put("campus", p.getCampusId() == null ? null : jdbc.queryForMap("select id, code, name from campuses where id = ?", p.getCampusId()));
        out.put("faculty", p.getFacultyId() == null ? null : jdbc.queryForMap("select id, name from faculties where id = ?", p.getFacultyId()));
        out.put("cohort", p.getCohort());
        out.put("bio", p.getBio());
        out.put("blindMode", p.isBlindMode());
        out.put("verified", p.isVerified());
        out.put("crushDiscoverable", p.isCrushDiscoverable());
        return out;
    }

    private List<Map<String, Object>> photoViews(UUID viewer, UUID owner) {
        return photos.findByUserIdAndStatusOrderByPosition(owner, "ACTIVE").stream()
                .map(ph -> Map.<String, Object>of(
                        "id", ph.getId(),
                        "position", ph.getPosition(),
                        "url", media.signedPhotoUrl(viewer, owner, ph.getOriginalKey(), ph.getBlurredKey())))
                .toList();
    }

    private List<Short> interestIds(UUID uid) {
        return jdbc.queryForList("select interest_id from user_interests where user_id = ?", Short.class, uid);
    }

    @Transactional
    public Map<String, Object> addPhoto(UUID uid, String tmpKey) {
        if (photos.countByUserIdAndStatus(uid, "ACTIVE") >= 6) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Max 6 photos");
        }
        MediaApi.PhotoKeys keys = media.processProfilePhoto(uid, tmpKey);
        ProfilePhoto ph = new ProfilePhoto();
        ph.setId(UUID.randomUUID());
        ph.setUserId(uid);
        ph.setOriginalKey(keys.originalKey());
        ph.setBlurredKey(keys.blurredKey());
        ph.setPosition((short) photos.countByUserIdAndStatus(uid, "ACTIVE"));
        ph.setStatus("ACTIVE");
        photos.save(ph);
        return Map.of("id", ph.getId(), "url", media.signedPhotoUrl(uid, uid, ph.getOriginalKey(), ph.getBlurredKey()));
    }

    @Transactional
    public void reorderPhotos(UUID uid, List<UUID> ids) {
        for (int i = 0; i < ids.size(); i++) {
            int updated = jdbc.update("update profile_photos set position = ? where id = ? and user_id = ?", (short) i, ids.get(i), uid);
            if (updated == 0) {
                throw AppException.of(ErrorCode.BAD_REQUEST, "Photo not owned by you");
            }
        }
    }

    @Transactional
    public void deletePhoto(UUID uid, UUID photoId) {
        ProfilePhoto ph = photos.findById(photoId)
                .orElseThrow(() -> AppException.of(ErrorCode.NOT_FOUND, "Photo not found"));
        if (!ph.getUserId().equals(uid) || !"ACTIVE".equals(ph.getStatus())) {
            throw AppException.of(ErrorCode.NOT_FOUND, "Photo not found");
        }
        if (photos.countByUserIdAndStatus(uid, "ACTIVE") <= 1) {
            throw AppException.of(ErrorCode.MUST_KEEP_PHOTO, "Must keep at least one photo");
        }
        ph.setStatus("REMOVED");
        photos.save(ph);
        media.deleteObject(ph.getOriginalKey());
        media.deleteObject(ph.getBlurredKey());
    }

    @Transactional
    public void putMode(UUID uid, String mode, ModeRequest req) {
        if (!MODES.contains(mode)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid mode");
        }
        List<Map<String, Object>> currentRows = jdbc.queryForList(
                "select is_active, interested_in, age_min, age_max, campus_filter, verified_only " +
                        "from profile_modes where user_id = ? and mode = ?", uid, mode);
        Map<String, Object> cur = currentRows.isEmpty() ? null : currentRows.get(0);

        int ageMin = req.ageMin() != null ? req.ageMin() : (cur != null ? ((Number) cur.get("age_min")).intValue() : 18);
        int ageMax = req.ageMax() != null ? req.ageMax() : (cur != null ? ((Number) cur.get("age_max")).intValue() : 30);
        if (ageMin < 18 || ageMax > 60 || ageMax < ageMin) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid age range");
        }
        List<String> interestedIn;
        if (req.interestedIn() != null && !req.interestedIn().isEmpty()) {
            interestedIn = req.interestedIn();
        } else if (cur != null && cur.get("interested_in") instanceof java.sql.Array sqlArr) {
            try {
                interestedIn = List.of((String[]) sqlArr.getArray());
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
            }
        } else {
            interestedIn = List.of("MALE", "FEMALE", "OTHER");
        }
        if (!GENDERS.containsAll(interestedIn)) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Invalid interestedIn");
        }
        List<Short> campusFilter;
        if (req.campusFilter() != null) {
            campusFilter = req.campusFilter();
        } else if (cur != null && cur.get("campus_filter") instanceof java.sql.Array sqlArr) {
            try {
                campusFilter = List.of((Short[]) sqlArr.getArray());
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
            }
        } else {
            campusFilter = null;
        }
        boolean active = req.isActive() != null ? req.isActive() : (cur == null || Boolean.TRUE.equals(cur.get("is_active")));
        boolean verifiedOnly = req.verifiedOnly() != null ? req.verifiedOnly() : (cur != null && Boolean.TRUE.equals(cur.get("verified_only")));
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "insert into profile_modes (user_id, mode, is_active, interested_in, age_min, age_max, campus_filter, verified_only) " +
                            "values (?, ?, ?, ?, ?, ?, ?, ?) on conflict (user_id, mode) do update set " +
                            "is_active = excluded.is_active, interested_in = excluded.interested_in, age_min = excluded.age_min, " +
                            "age_max = excluded.age_max, campus_filter = excluded.campus_filter, verified_only = excluded.verified_only");
            ps.setObject(1, uid);
            ps.setString(2, mode);
            ps.setBoolean(3, active);
            ps.setArray(4, con.createArrayOf("varchar", interestedIn.toArray()));
            ps.setInt(5, ageMin);
            ps.setInt(6, ageMax);
            ps.setArray(7, campusFilter == null || campusFilter.isEmpty()
                    ? null : con.createArrayOf("smallint", campusFilter.toArray()));
            ps.setBoolean(8, verifiedOnly);
            return ps;
        });
    }

    @Transactional
    public void putInterests(UUID uid, List<Short> ids) {
        if (ids.size() > 10) {
            throw AppException.of(ErrorCode.BAD_REQUEST, "Max 10 interests");
        }
        jdbc.update("delete from user_interests where user_id = ?", uid);
        for (Short id : ids) {
            jdbc.update("insert into user_interests (user_id, interest_id) values (?, ?) on conflict do nothing", uid, id);
        }
    }

    public Map<String, Object> catalog() {
        return Map.of(
                "campuses", jdbc.queryForList("select id, code, name from campuses where school_id = 1 order by id"),
                "faculties", jdbc.queryForList("select id, name from faculties where school_id = 1 order by name"),
                "interests", jdbc.queryForList("select id, name, category from interests order by category, name"));
    }

    public void touch(UUID uid) {
        jdbc.update("update profiles set last_active_at = now() where user_id = ?", uid);
    }

    private List<Map<String, Object>> modeViews(UUID uid) {
        return jdbc.queryForList("select mode, is_active, interested_in, age_min, age_max, campus_filter, verified_only " +
                        "from profile_modes where user_id = ?", uid).stream()
                .map(row -> {
                    Map<String, Object> m = new LinkedHashMap<>(row);
                    m.put("interested_in", arrayToList(row.get("interested_in")));
                    m.put("campus_filter", arrayToList(row.get("campus_filter")));
                    return m;
                }).toList();
    }

    private Object arrayToList(Object value) {
        try {
            if (value instanceof java.sql.Array arr) {
                Object raw = arr.getArray();
                return raw instanceof Object[] items ? java.util.Arrays.asList(items) : raw;
            }
            return value;
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
