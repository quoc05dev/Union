package vn.union.auth.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.union.common.AppException;
import vn.union.common.ErrorCode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthFlowTests {

    @Autowired
    AuthService auth;
    @Autowired
    JwtService jwt;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MockMvc mvc;
    @Autowired
    jakarta.persistence.EntityManager em;

    private AuthService.LoginResult login(String sub) {
        return auth.login(null, sub, sub + "@test.union.vn", true, "2026-12", "test", null);
    }

    @Test
    void loginIssuesTokensAndRequiresConsent() {
        String sub = "auth-" + UUID.randomUUID();
        assertThatThrownBy(() -> auth.login(null, sub, sub + "@test.union.vn", false, null, null, null))
                .isInstanceOf(AppException.class);
        AuthService.LoginResult result = login(sub);
        assertThat(result.tokens().accessToken()).isNotBlank();
        assertThat(result.tokens().refreshToken()).isNotBlank();
    }

    @Test
    void bannedSubCannotLogin() {
        String sub = "banned-" + UUID.randomUUID();
        jdbc.update("insert into banned_accounts (google_sub, reason) values (?, 'test')", sub);
        assertThatThrownBy(() -> login(sub))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ErrorCode.BANNED);
    }

    @Test
    void rotationAndGraceWithin15Seconds() {
        AuthService.LoginResult first = login("grace-" + UUID.randomUUID());
        AuthService.TokenPair rotated = auth.refresh(first.tokens().refreshToken());
        assertThat(rotated.refreshToken()).isNotEqualTo(first.tokens().refreshToken());

        AuthService.TokenPair grace = auth.refresh(first.tokens().refreshToken());
        assertThat(grace.refreshToken()).isEqualTo(rotated.refreshToken());
        assertThat(grace.accessToken()).isEqualTo(rotated.accessToken());
    }

    @Test
    void reuseAfterGraceRevokesWholeFamily() {
        AuthService.LoginResult first = login("reuse-" + UUID.randomUUID());
        AuthService.TokenPair rotated = auth.refresh(first.tokens().refreshToken());
        em.flush();
        jdbc.update("update refresh_tokens set revoked_at = now() - interval '20 seconds' " +
                "where token_hash = ?", AuthService.sha256(first.tokens().refreshToken()));
        em.clear();

        assertThatThrownBy(() -> auth.refresh(first.tokens().refreshToken()))
                .isInstanceOf(AppException.class);

        Integer active = jdbc.queryForObject(
                "select count(*) from refresh_tokens where family_id = (select family_id from refresh_tokens where token_hash = ?) " +
                        "and revoked_at is null", Integer.class, AuthService.sha256(rotated.refreshToken()));
        assertThat(active).isZero();
        assertThatThrownBy(() -> auth.refresh(rotated.refreshToken()))
                .isInstanceOf(AppException.class);
    }

    @Test
    void logoutRevokesRefreshTokenWithoutActiveJwtAndSecurityCodesMatch() throws Exception {
        AuthService.LoginResult logged = login("logout-" + UUID.randomUUID());
        auth.logout(null, logged.tokens().refreshToken(), null);
        em.flush();
        em.clear();
        assertThatThrownBy(() -> auth.refresh(logged.tokens().refreshToken()))
                .isInstanceOf(AppException.class);

        // Unauthenticated protected call returns 401 (for F5 refresh), non-admin on /admin returns 403 (not 500)
        mvc.perform(get("/me/profile")).andExpect(status().isUnauthorized());
        String userJwt = jwt.createAccessToken(logged.userId(), "USER");
        mvc.perform(get("/admin/reports").header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isForbidden());
    }
}
