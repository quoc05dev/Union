package vn.union.chat.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.union.safety.AccountClosedEvent;

@Component("chatAccountClosedListener")
@RequiredArgsConstructor
public class AccountClosedListener {

    private final SessionTracker tracker;

    @EventListener
    public void onClosed(AccountClosedEvent event) {
        tracker.closeUser(event.userId());
    }
}
