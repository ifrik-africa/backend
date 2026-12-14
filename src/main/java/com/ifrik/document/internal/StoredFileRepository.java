package com.ifrik.document.internal;

import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {

    @Query("select f.storageKey from StoredFile f")
    Set<String> findAllStorageKeys();
}
