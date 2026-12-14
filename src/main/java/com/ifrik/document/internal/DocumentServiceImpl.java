package com.ifrik.document.internal;

import com.ifrik.document.DocumentService;
import com.ifrik.document.FilePurpose;
import com.ifrik.document.FileStorage;
import com.ifrik.document.StoredFileRef;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Hashing;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class DocumentServiceImpl implements DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentServiceImpl.class);

    private final StoredFileRepository files;
    private final FileStorage storage;
    private final StorageProperties properties;
    private final Clock clock;

    DocumentServiceImpl(StoredFileRepository files, FileStorage storage, StorageProperties properties, Clock clock) {
        this.files = files;
        this.storage = storage;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public StoredFileRef store(UUID ownerUserId, FilePurpose purpose, String originalName, byte[] content) {
        if (content == null || content.length == 0) {
            throw ApiException.validation("file", "Le fichier est vide ou absent.");
        }
        long max = properties.maxFileSize().toBytes();
        if (content.length > max) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE,
                    "Le fichier dépasse " + properties.maxFileSize().toMegabytes() + " Mo.");
        }
        String contentType = FileTypes.detect(content)
                .orElseThrow(() -> new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE));
        String key = UUID.randomUUID().toString().replace("-", "");
        try {
            storage.write(key, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Écriture du fichier impossible", e);
        }
        deleteOnRollback(key);
        StoredFile file = new StoredFile(ownerUserId, purpose, sanitize(originalName), contentType, content.length,
                Hashing.sha256(content), key, clock.instant());
        return files.save(file).toRef();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFileRef> find(UUID fileId) {
        return files.findById(fileId).map(StoredFile::toRef);
    }

    /** Pour le téléchargement : métadonnées et clé de stockage. */
    @Transactional(readOnly = true)
    public Optional<StoredFile> findEntity(UUID fileId) {
        return files.findById(fileId);
    }

    @Override
    public int cleanupOrphans(Duration minAge) {
        try {
            Set<String> known = files.findAllStorageKeys();
            Instant cutoff = clock.instant().minus(minAge);
            int deleted = 0;
            for (FileStorage.StoredObject object : storage.list()) {
                if (!known.contains(object.key()) && !object.lastModified().isAfter(cutoff)) {
                    storage.delete(object.key());
                    deleted++;
                }
            }
            if (deleted > 0) {
                log.info("{} fichier(s) orphelin(s) supprimé(s)", deleted);
            }
            return deleted;
        } catch (IOException e) {
            throw new UncheckedIOException("Nettoyage des fichiers impossible", e);
        }
    }

    private void deleteOnRollback(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storage.delete(key);
                    } catch (IOException e) {
                        log.warn("Fichier {} non supprimé après annulation ; le nettoyage quotidien s'en chargera", key);
                    }
                }
            }
        });
    }

    private static String sanitize(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "fichier";
        }
        String name = originalName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (name.isEmpty()) {
            return "fichier";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }
}
