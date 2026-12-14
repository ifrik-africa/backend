package com.ifrik.demo.internal;

import com.ifrik.document.DocumentService;
import com.ifrik.shared.DemoResettable;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Remise à zéro de la démo (ADR 0002) : dans une seule transaction, vide le registre d'événements, appelle la remise à
 * zéro de chaque module dans l'ordre inverse des dépendances, puis recharge le jeu. Après la validation, les anciens
 * fichiers (qui n'ont plus de ligne en base) sont effacés sans délai d'âge.
 */
@Service
@Profile("demo")
class DemoResetService {

    private static final Logger log = LoggerFactory.getLogger(DemoResetService.class);

    private final List<DemoResettable> resettables;
    private final DemoDataLoader loader;
    private final DocumentService documents;
    private final JdbcTemplate jdbc;

    DemoResetService(List<DemoResettable> resettables, DemoDataLoader loader, DocumentService documents,
            JdbcTemplate jdbc) {
        this.resettables = resettables.stream().sorted(Comparator.comparingInt(DemoResettable::demoResetOrder)).toList();
        this.loader = loader;
        this.documents = documents;
        this.jdbc = jdbc;
    }

    @Transactional
    public void reset() {
        jdbc.execute("truncate table event_publication");
        for (DemoResettable resettable : resettables) {
            resettable.resetForDemo();
        }
        loader.load();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                int removed = documents.cleanupOrphans(Duration.ZERO);
                log.info("Démo remise à zéro ; {} ancien(s) fichier(s) effacé(s).", removed);
            }
        });
    }
}
