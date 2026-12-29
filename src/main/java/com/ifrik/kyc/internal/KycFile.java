package com.ifrik.kyc.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.kyc.KycStatus;
import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Dossier KYC d'un client (un seul par client). Les changements de statut passent par {@link KycTransitions}. */
@Entity
@Table(name = "kyc_file")
class KycFile extends AuditedEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private KycStatus status;

    @Column(name = "profile_type", nullable = false, length = 20)
    private String profileType = "INDIVIDUAL";

    @Column(name = "last_name", length = 100)
    private String lastName;

    @Column(name = "first_names", length = 150)
    private String firstNames;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "nationality", length = 2)
    private String nationality;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "residence_country", length = 2)
    private String residenceCountry;

    @Column(name = "phone", length = 16)
    private String phone;

    @Column(name = "email", length = 254)
    private String email;

    @Column(name = "address_line", length = 200)
    private String addressLine;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "id_type", nullable = false, length = 10)
    private String idType = "CNI";

    @Column(name = "id_number", length = 50)
    private String idNumber;

    @Column(name = "id_issue_date")
    private LocalDate idIssueDate;

    @Column(name = "id_expiry_date")
    private LocalDate idExpiryDate;

    @Column(name = "status_reason")
    private String statusReason;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "counter_agency_id")
    private UUID counterAgencyId;

    @Column(name = "counter_agency_label", length = 200)
    private String counterAgencyLabel;

    @Column(name = "checked_by")
    private UUID checkedBy;

    @Column(name = "checked_at")
    private Instant checkedAt;

    @Column(name = "check_note")
    private String checkNote;

    protected KycFile() {
    }

    KycFile(UUID userId) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.status = KycStatus.DRAFT;
    }

    record Details(String lastName, String firstNames, LocalDate birthDate, String nationality,
            String residenceCountry, String phone, String email, String addressLine, String city, String idNumber,
            LocalDate idIssueDate, LocalDate idExpiryDate) {
    }

    void updateDetails(Details d) {
        this.lastName = d.lastName();
        this.firstNames = d.firstNames();
        this.birthDate = d.birthDate();
        this.nationality = d.nationality();
        this.residenceCountry = d.residenceCountry();
        this.phone = d.phone();
        this.email = d.email();
        this.addressLine = d.addressLine();
        this.city = d.city();
        this.idNumber = d.idNumber();
        this.idIssueDate = d.idIssueDate();
        this.idExpiryDate = d.idExpiryDate();
    }

    void submit(Instant now) {
        this.status = KycStatus.SUBMITTED;
        this.submittedAt = now;
        this.statusReason = null;
    }

    void decide(KycStatus to, UUID operatorId, Instant now, String reason) {
        this.status = to;
        this.decidedAt = now;
        this.decidedBy = operatorId;
        this.statusReason = reason;
    }

    /** L'agence qui remplit le dossier au guichet ; la dernière qui l'a fait. */
    void handleAt(UUID agencyId, String label) {
        this.counterAgencyId = agencyId;
        this.counterAgencyLabel = label;
    }

    void check(UUID agentId, Instant now, String note) {
        this.checkedBy = agentId;
        this.checkedAt = now;
        this.checkNote = note;
    }

    /** Le client soumet lui même ou le dossier est rouvert : le contrôle du guichet ne vaut plus. */
    void clearCheck() {
        check(null, null, null);
    }

    void reopen() {
        this.status = KycStatus.DRAFT;
        this.statusReason = null;
        this.decidedAt = null;
        this.decidedBy = null;
        clearCheck();
    }

    /** Une pièce qui expire aujourd'hui n'est plus acceptée, comme à la soumission. */
    boolean isExpired(LocalDate today) {
        return status == KycStatus.VALIDATED && idExpiryDate != null && !idExpiryDate.isAfter(today);
    }

    UUID getCounterAgencyId() {
        return counterAgencyId;
    }

    String getCounterAgencyLabel() {
        return counterAgencyLabel;
    }

    UUID getCheckedBy() {
        return checkedBy;
    }

    Instant getCheckedAt() {
        return checkedAt;
    }

    String getCheckNote() {
        return checkNote;
    }

    UUID getDecidedBy() {
        return decidedBy;
    }

    UUID getUserId() {
        return userId;
    }

    KycStatus getStatus() {
        return status;
    }

    String getProfileType() {
        return profileType;
    }

    String getLastName() {
        return lastName;
    }

    String getFirstNames() {
        return firstNames;
    }

    LocalDate getBirthDate() {
        return birthDate;
    }

    String getNationality() {
        return nationality;
    }

    String getResidenceCountry() {
        return residenceCountry;
    }

    String getPhone() {
        return phone;
    }

    String getEmail() {
        return email;
    }

    String getAddressLine() {
        return addressLine;
    }

    String getCity() {
        return city;
    }

    String getIdType() {
        return idType;
    }

    String getIdNumber() {
        return idNumber;
    }

    LocalDate getIdIssueDate() {
        return idIssueDate;
    }

    LocalDate getIdExpiryDate() {
        return idExpiryDate;
    }

    String getStatusReason() {
        return statusReason;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }

    Instant getDecidedAt() {
        return decidedAt;
    }
}
