package vn.union.notification.internal;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import vn.union.config.UnionProperties;

import java.io.FileInputStream;
import java.util.List;

@Slf4j
@Component
public class FcmSender {

    private final boolean enabled;
    private final DeviceTokenRepository devices;

    public FcmSender(UnionProperties props, DeviceTokenRepository devices) {
        this.devices = devices;
        boolean ok = false;
        String path = props.getFcm().getCredentials();
        if (path != null && !path.isBlank()) {
            try (FileInputStream in = new FileInputStream(path)) {
                if (FirebaseApp.getApps().isEmpty()) {
                    FirebaseApp.initializeApp(FirebaseOptions.builder()
                            .setCredentials(GoogleCredentials.fromStream(in)).build());
                }
                ok = true;
            } catch (Exception e) {
                log.warn("FCM credentials invalid, push disabled: {}", e.getMessage());
            }
        }
        this.enabled = ok;
        if (!ok) {
            // shortcut: push is log-only until FCM_CREDENTIALS is provided; in-app + WS notifications still work
            log.info("FCM not configured; push notifications are log-only");
        }
    }

    public void push(java.util.UUID userId, String title) {
        List<DeviceToken> tokens = devices.findByUserId(userId);
        if (tokens.isEmpty()) {
            return;
        }
        if (!enabled) {
            log.info("[push:log-only] user={} title={}", userId, title);
            return;
        }
        try {
            var response = FirebaseMessaging.getInstance().sendEachForMulticast(MulticastMessage.builder()
                    .addAllTokens(tokens.stream().map(DeviceToken::getToken).toList())
                    .putData("title", title)
                    .build());
            for (int i = 0; i < response.getResponses().size(); i++) {
                var r = response.getResponses().get(i);
                if (!r.isSuccessful() && r.getException() != null
                        && String.valueOf(r.getException().getMessagingErrorCode()).contains("UNREGISTERED")) {
                    devices.deleteById(tokens.get(i).getToken());
                }
            }
        } catch (Exception e) {
            log.warn("FCM send failed: {}", e.getMessage());
        }
    }
}
