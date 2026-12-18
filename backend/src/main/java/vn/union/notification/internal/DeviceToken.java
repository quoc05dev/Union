package vn.union.notification.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "device_tokens")
public class DeviceToken {

    @Id
    private String token;

    @Column(name = "user_id")
    private UUID userId;

    private String platform;
}
