package com.ifrik.document.internal;

import com.ifrik.document.DocumentService;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tâche quotidienne : supprime les fichiers sans ligne en base depuis plus d'une heure (ADR 0001). */
@Component
class DocumentMaintenance {

    private final DocumentService documents;

    DocumentMaintenance(DocumentService documents) {
        this.documents = documents;
    }

    @Scheduled(cron = "${ifrik.jobs.orphan-files-cron:0 30 3 * * *}", zone = "Africa/Douala")
    void cleanupOrphans() {
        documents.cleanupOrphans(Duration.ofHours(1));
    }
}
