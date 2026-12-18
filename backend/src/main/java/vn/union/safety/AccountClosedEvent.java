package vn.union.safety;

import java.util.UUID;

public record AccountClosedEvent(UUID userId, String reason) {
}
