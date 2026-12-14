package com.ifrik.collection;

import java.util.List;
import java.util.UUID;

/** Paramétrage des référentiels (admin, et chargement du jeu de démo). */
public interface CollectionAdmin {

    CorridorView updateCorridor(UUID id, Integer feeRateBp, Boolean active, Long version);

    List<CollectionPointView> collectionPoints(String country);

    CollectionPointView createCollectionPoint(CollectionPointCommand command);

    CollectionPointView updateCollectionPoint(UUID id, CollectionPointCommand command, Long version);

    List<PayoutMethodView> payoutOptions();

    PayoutMethodView updatePayoutOption(UUID id, Availability availability, List<MobileOperator> operators,
            Long version);

    PayoutPointView createPayoutPoint(String country, String name, String city, String address);
}
