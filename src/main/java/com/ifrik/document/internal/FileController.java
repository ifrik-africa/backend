package com.ifrik.document.internal;

import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import java.nio.charset.StandardCharsets;
import com.ifrik.document.FileAccessRule;
import com.ifrik.document.FileStorage;

/**
 * Téléchargement authentifié : le propriétaire, un opérateur ou admin, ou un profil autorisé par une
 * {@link FileAccessRule}. Sinon 404, pour ne pas révéler l'existence du fichier. En-têtes attachment et nosniff (ADR 0001).
 */
@RestController
@Tag(name = "Fichiers")
class FileController {

    private final DocumentServiceImpl documents;
    private final FileStorage storage;
    private final List<FileAccessRule> rules;

    FileController(DocumentServiceImpl documents, FileStorage storage, List<FileAccessRule> rules) {
        this.documents = documents;
        this.storage = storage;
        this.rules = rules;
    }

    @GetMapping("/api/v1/files/{id}")
    @Operation(summary = "Télécharger un fichier (pièce KYC ou justificatif)")
    ResponseEntity<InputStreamResource> download(Actor actor, @PathVariable UUID id) throws IOException {
        StoredFile file = documents.findEntity(id)
                .filter(f -> actor.isStaff() || f.toRef().ownerUserId().equals(actor.userId())
                        || rules.stream().anyMatch(r -> r.canRead(actor, f.toRef())))
                .orElseThrow(() -> ApiException.notFound("Fichier introuvable."));
        var ref = file.toRef();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(ref.contentType()))
                .contentLength(ref.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(ref.originalName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(storage.read(file.getStorageKey())));
    }
}
