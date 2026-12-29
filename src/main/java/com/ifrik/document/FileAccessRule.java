package com.ifrik.document;

import com.ifrik.shared.Actor;

/**
 * Règle fournie par un autre module pour ouvrir un fichier à un profil habilité, en plus de son propriétaire et
 * d'IFRIK, sans que document dépende de ce module.
 */
public interface FileAccessRule {

    boolean canRead(Actor actor, StoredFileRef file);
}
