package org.las.log.storageadmin;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.storage.ContentFileMapper;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public class StorageAdminRuntimeConfiguration {
    @Bean
    ContentStorageOperations contentStorageOperations(
            ContentFileStore store,
            ContentFileMapper catalog,
            StorageResourceMapper resources,
            ContentStorageCoordinator coordinator,
            TimeAuthority time) {
        return new ContentStorageOperations(store, catalog, resources::usage, coordinator, time);
    }

    @Bean
    StorageAdministration storageAdministration(
            ContentAccess access,
            StorageResourceMapper resources,
            ContentStorageOperations operations,
            ProtectedCursor cursors,
            TimeAuthority time) {
        return new StorageAdministration(access, resources, operations, cursors, time);
    }
}
