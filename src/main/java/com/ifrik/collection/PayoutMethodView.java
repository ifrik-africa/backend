package com.ifrik.collection;

import java.util.List;
import java.util.UUID;

/**
 * Mode de réception proposé dans un pays, avec les champs attendus dans {@code payoutDetails},
 * les opérateurs Mobile Money et les points de retrait actifs.
 */
public record PayoutMethodView(UUID id, String country, PayoutMethod method, Availability availability,
        List<String> requiredFields, List<MobileOperator> operators, List<PayoutPointView> payoutPoints, Long version) {
}
