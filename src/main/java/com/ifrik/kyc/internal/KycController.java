package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycDraft;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycService;
import com.ifrik.kyc.KycSide;
import com.ifrik.shared.Actor;
import com.ifrik.shared.web.VersionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Dossier KYC du client connecté (écrans C03 et C04). */
@RestController
@RequestMapping("/api/v1/kyc/me")
@Tag(name = "KYC (client)")
class KycController {

    private final KycService kyc;

    KycController(KycService kyc) {
        this.kyc = kyc;
    }

    record KycDraftRequest(
            String profileType,
            @Size(max = 100) String lastName,
            @Size(max = 150) String firstNames,
            LocalDate birthDate,
            @Size(max = 2) String nationality,
            @Size(max = 2) String residenceCountry,
            @Size(max = 25) String phone,
            @Size(max = 254) String email,
            @Size(max = 200) String addressLine,
            @Size(max = 100) String city,
            String idType,
            @Size(max = 50) String idNumber,
            LocalDate idIssueDate,
            LocalDate idExpiryDate,
            List<KycDraft.ConsentAcceptance> acceptedConsents,
            Long version) {

        KycDraft toDraft() {
            return new KycDraft(profileType, lastName, firstNames, birthDate, nationality, residenceCountry, phone,
                    email, addressLine, city, idType, idNumber, idIssueDate, idExpiryDate, acceptedConsents, version);
        }
    }

    @GetMapping
    @Operation(summary = "Mon dossier KYC (statut NOT_SUBMITTED s'il n'existe pas encore)")
    KycFileView get(Actor actor) {
        return kyc.getMine(actor);
    }

    @PutMapping
    @Operation(summary = "Enregistrer le dossier en brouillon (modifiable en DRAFT ou COMPLEMENT_REQUESTED)")
    KycFileView save(Actor actor, @Valid @RequestBody KycDraftRequest request) {
        return kyc.saveDraft(actor, request.toDraft());
    }

    @PostMapping(path = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Envoyer le recto (FRONT) ou le verso (BACK) de la CNI ; remplace la face déjà présente")
    ResponseEntity<KycFileView> upload(Actor actor, @RequestParam("side") KycSide side,
            @RequestPart("file") MultipartFile file) throws IOException {
        KycFileView view = kyc.uploadDocument(actor, side, file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @DeleteMapping("/documents/{documentId}")
    @Operation(summary = "Retirer une pièce tant que le dossier est modifiable")
    KycFileView removeDocument(Actor actor, @PathVariable UUID documentId) {
        return kyc.removeDocument(actor, documentId);
    }

    @PostMapping("/submit")
    @Operation(summary = "Soumettre le dossier ; KYC_INCOMPLETE avec la liste des manques s'il est incomplet")
    KycFileView submit(Actor actor, @Valid @RequestBody VersionRequest request) {
        return kyc.submit(actor, request.version());
    }
}
