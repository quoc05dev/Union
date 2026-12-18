package vn.union.media.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.union.config.UnionProperties;

@Configuration
public class StorageConfig {

    @Bean
    public Storage storage(UnionProperties props, LocalStorage local) {
        var r2 = props.getStorage().getR2();
        if ("r2".equalsIgnoreCase(props.getStorage().getMode())
                && r2.getEndpoint() != null && !r2.getEndpoint().isBlank()) {
            return new S3Storage(r2);
        }
        // shortcut: local filesystem storage for dev/demo; switch STORAGE_MODE=r2 with real R2 keys before production
        return local;
    }
}
