package com.ifrik.document;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Enregistrement des fichiers pour les autres modules. À appeler dans une transaction : le fichier est écrit sur
 * disque, puis ses métadonnées en base ; si la transaction échoue, le fichier est supprimé juste après.
 */
public interface DocumentService {

    /** Vérifie la taille et le type réel (JPEG, PNG, PDF), puis stocke. */
    StoredFileRef store(UUID ownerUserId, FilePurpose purpose, String originalName, byte[] content);

    Optional<StoredFileRef> find(UUID fileId);

    /** Supprime les fichiers sans ligne en base plus vieux que {@code minAge}. Renvoie le nombre supprimé. */
    int cleanupOrphans(Duration minAge);
}
