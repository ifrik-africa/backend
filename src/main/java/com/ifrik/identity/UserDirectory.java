package com.ifrik.identity;

import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Role;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

/** Lecture et création des comptes, pour les autres modules. */
public interface UserDirectory {

    Optional<UserSummary> find(UUID id);

    Map<UUID, UserSummary> findAll(Collection<UUID> ids);

    Optional<UserSummary> findByEmail(String email);

    Optional<UserSummary> findByPhone(String phone);

    /** Recherche par nom, e-mail ou téléphone (insensible à la casse), filtrée par rôle si demandé. */
    PageResponse<UserSummary> search(Role role, String query, Pageable pageable);

    /** Crée un compte ; refuse un e-mail ou un téléphone déjà utilisé. */
    UserSummary createUser(NewUser newUser);
}
