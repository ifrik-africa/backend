package com.ifrik.identity.internal;

import com.ifrik.shared.Role;
import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "app_user")
class AppUser extends AuditedEntity {

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "phone", nullable = false, length = 16)
    private String phone;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_by")
    private UUID createdBy;

    protected AppUser() {
    }

    AppUser(String email, String phone, String displayName, String passwordHash, Role role, UUID createdBy) {
        super(UUID.randomUUID());
        this.email = email;
        this.phone = phone;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = true;
        this.createdBy = createdBy;
    }

    String getEmail() {
        return email;
    }

    String getPhone() {
        return phone;
    }

    String getDisplayName() {
        return displayName;
    }

    String getPasswordHash() {
        return passwordHash;
    }

    Role getRole() {
        return role;
    }

    boolean isEnabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    com.ifrik.identity.UserSummary toSummary() {
        return new com.ifrik.identity.UserSummary(getId(), email, phone, displayName, role, enabled, getCreatedAt(),
                getVersion());
    }
}
