package com.ifrik.collection;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lecture des référentiels, devis et contrôle des coordonnées de réception, pour les autres modules. */
public interface CollectionCatalog {

    List<CountryView> countries();

    Optional<CountryView> country(String code);

    List<CorridorView> corridors();

    Optional<CorridorView> corridor(UUID id);

    /**
     * Calcule frais et total pour un sens et un montant, sans rien créer.
     * Refuse un pays identique (SAME_COUNTRY) ou un corridor inconnu ou inactif (CORRIDOR_NOT_AVAILABLE).
     */
    Quote quote(String originCountry, String destinationCountry, long amountXaf);

    /** Instructions de dépôt du pays d'origine, avec la mention de démonstration. */
    DepositInstructions depositInstructions(String originCountry);

    Optional<CollectionPointView> collectionPoint(UUID id);

    List<PayoutMethodView> payoutMethods(String destinationCountry);

    /**
     * Vérifie le mode de réception et ses coordonnées pour le pays de destination et renvoie la copie normalisée
     * à figer dans le transfert. Mode absent ou « à venir » : PAYOUT_METHOD_NOT_AVAILABLE ; coordonnées
     * invalides : VALIDATION_ERROR champ par champ.
     */
    Map<String, Object> validatePayout(String destinationCountry, PayoutMethod method, Map<String, Object> details);
}
