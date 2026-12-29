package com.ifrik.counter.internal;

import com.ifrik.kyc.KycDraft;
import com.ifrik.kyc.KycSide;
import com.ifrik.shared.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Fiche client et KYC manuel au guichet de l'agent. */
@RestController
@RequestMapping("/api/v1/agent/clients")
@Tag(name = "Agent : fiche client et KYC")
class AgentClientController {

    private final CounterClients clients;

    AgentClientController(CounterClients clients) {
        this.clients = clients;
    }

    /** Identité et pièce (CNI) du client. {@code version} : celle de la fiche lue, si elle existe déjà. */
    record IdentityBody(
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Size(max = 150) String firstNames,
            @NotNull LocalDate birthDate,
            @NotBlank @Size(max = 2) String nationality,
            @NotBlank @Size(max = 2) String residenceCountry,
            @Size(max = 254) String email,
            @Size(max = 200) String addressLine,
            @Size(max = 100) String city,
            @NotBlank @Size(max = 50) String idNumber,
            LocalDate idIssueDate,
            @NotNull LocalDate idExpiryDate,
            List<KycDraft.ConsentAcceptance> acceptedConsents,
            Long version) {

        KycDraft toDraft() {
            return new KycDraft(null, lastName, firstNames, birthDate, nationality, residenceCountry, null, email,
                    addressLine, city, null, idNumber, idIssueDate, idExpiryDate, acceptedConsents, version);
        }
    }

    record NewClientBody(@NotBlank @Size(max = 25) String phone, @NotNull @Valid IdentityBody identity) {
    }

    record CheckBody(@NotNull Long version,
            @NotNull @AssertTrue(message = "Confirmez avoir vu la pièce originale et reconnu le client.")
            Boolean identityConfirmed,
            @Size(max = 1000) String note) {
    }

    @GetMapping
    @Operation(summary = "Rechercher un client : téléphone ou numéro de pièce exact, ou nom parmi les clients de mon agence")
    List<CounterClients.Match> search(Actor actor, @RequestParam String q) {
        return clients.search(actor, q);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer la fiche d'un client présent au guichet, sans compte en ligne")
    ClientCard create(Actor actor, @Valid @RequestBody NewClientBody body) {
        return clients.create(actor, body.phone(), body.identity().toDraft());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Fiche : identité, pièce, statut KYC, contrôle de l'agent, date et auteur de la décision")
    ClientCard get(Actor actor, @PathVariable UUID id) {
        return clients.get(actor, id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Corriger la fiche, tant que le KYC est modifiable ou si la pièce a expiré")
    ClientCard update(Actor actor, @PathVariable UUID id, @Valid @RequestBody IdentityBody body) {
        return clients.update(actor, id, body.toDraft());
    }

    @PostMapping(path = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Joindre le recto (FRONT) ou le verso (BACK) de la CNI ; remplace la face déjà présente")
    ClientCard attach(Actor actor, @PathVariable UUID id, @RequestParam("side") KycSide side,
            @RequestPart("file") MultipartFile file) throws IOException {
        return clients.attach(actor, id, side, file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/{id}/kyc-check")
    @Operation(summary = "Consigner mon contrôle d'identité et envoyer le dossier à l'approbation")
    ClientCard check(Actor actor, @PathVariable UUID id, @Valid @RequestBody CheckBody body) {
        return clients.check(actor, id, body.version(), body.note());
    }
}
