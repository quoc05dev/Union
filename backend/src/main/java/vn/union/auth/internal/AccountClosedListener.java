package vn.union.auth.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.union.safety.AccountClosedEvent;

@Component("authAccountClosedListener")
@RequiredArgsConstructor
public class AccountClosedListener {

    private final AuthService auth;

    @EventListener
    @Transactional
    public void onClosed(AccountClosedEvent event) {
        auth.revokeAll(event.userId());
    }
}
