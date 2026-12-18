package vn.union.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "union")
public class UnionProperties {

    private String privacyVersion = "2026-12";
    private Jwt jwt = new Jwt();
    private Auth auth = new Auth();
    private Cors cors = new Cors();
    private Ssr ssr = new Ssr();
    private Storage storage = new Storage();
    private Fcm fcm = new Fcm();
    private String deletionsLog = "./data/deletions.log";

    @Getter
    @Setter
    public static class Jwt {
        private String secret = "dev-only-secret-0123456789abcdef0123456789abcdef0123456789abcdef";
        private int accessTtlMinutes = 15;
        private int refreshTtlDays = 30;
    }

    @Getter
    @Setter
    public static class Auth {
        private boolean devMode;
        private boolean cookieSecure;
        private String googleClientId;
    }

    @Getter
    @Setter
    public static class Cors {
        private String allowedOrigins = "http://localhost:3000";
    }

    @Getter
    @Setter
    public static class Ssr {
        private String token = "dev-ssr-token";
    }

    @Getter
    @Setter
    public static class Storage {
        private String mode = "local";
        private String localDir = "./data/media";
        private String publicBase = "http://localhost:8080";
        private R2 r2 = new R2();
    }

    @Getter
    @Setter
    public static class R2 {
        private String endpoint;
        private String accessKey;
        private String secretKey;
        private String bucket = "union-media";
    }

    @Getter
    @Setter
    public static class Fcm {
        private String credentials;
    }
}
