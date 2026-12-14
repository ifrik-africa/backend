package com.ifrik.collection.internal;

import com.ifrik.collection.Availability;
import com.ifrik.collection.CollectionAdmin;
import com.ifrik.collection.CollectionPointCommand;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.CorridorView;
import com.ifrik.collection.MobileOperator;
import com.ifrik.collection.PayoutMethodView;
import com.ifrik.collection.PayoutPointView;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.Versions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class CollectionAdminService implements CollectionAdmin {

    private final CountryRepository countries;
    private final CorridorRepository corridors;
    private final CollectionPointRepository collectionPoints;
    private final PayoutOptionRepository payoutOptions;
    private final PayoutPointRepository payoutPoints;
    private final CollectionCatalogService catalog;

    CollectionAdminService(CountryRepository countries, CorridorRepository corridors,
            CollectionPointRepository collectionPoints, PayoutOptionRepository payoutOptions,
            PayoutPointRepository payoutPoints, CollectionCatalogService catalog) {
        this.countries = countries;
        this.corridors = corridors;
        this.collectionPoints = collectionPoints;
        this.payoutOptions = payoutOptions;
        this.payoutPoints = payoutPoints;
        this.catalog = catalog;
    }

    @Override
    public CorridorView updateCorridor(UUID id, Integer feeRateBp, Boolean active, Long version) {
        Corridor corridor = corridors.findById(id).orElseThrow(() -> ApiException.notFound("Corridor introuvable."));
        Versions.check(version, corridor.getVersion());
        if (feeRateBp != null && (feeRateBp < 0 || feeRateBp > 10_000)) {
            throw ApiException.validation("feeRateBp", "Le taux doit être compris entre 0 et 10 000 points de base.");
        }
        corridor.update(feeRateBp, active);
        return corridors.saveAndFlush(corridor).toView();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CollectionPointView> collectionPoints(String country) {
        List<CollectionPoint> points = country == null || country.isBlank()
                ? collectionPoints.findAllByOrderByCountryAscDisplayOrderAsc()
                : collectionPoints.findByCountryOrderByDisplayOrderAsc(country);
        return points.stream().map(CollectionPoint::toView).toList();
    }

    @Override
    public CollectionPointView createCollectionPoint(CollectionPointCommand command) {
        validate(command);
        CollectionPoint point = new CollectionPoint(command.country(), command.channel(), command.label().strip(),
                safeDetails(command.details()), command.availability(),
                command.displayOrder() == null ? 0 : command.displayOrder());
        return collectionPoints.saveAndFlush(point).toView();
    }

    @Override
    public CollectionPointView updateCollectionPoint(UUID id, CollectionPointCommand command, Long version) {
        CollectionPoint point = collectionPoints.findById(id)
                .orElseThrow(() -> ApiException.notFound("Point de collecte introuvable."));
        Versions.check(version, point.getVersion());
        validate(command);
        if (!point.getCountry().equals(command.country())) {
            throw ApiException.validation("country", "Le pays d'un point de collecte ne peut pas changer.");
        }
        point.update(command.channel(), command.label().strip(), safeDetails(command.details()),
                command.availability(), command.displayOrder() == null ? 0 : command.displayOrder());
        return collectionPoints.saveAndFlush(point).toView();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayoutMethodView> payoutOptions() {
        return payoutOptions.findAllByOrderByCountryAscMethodAsc().stream().map(catalog::toView).toList();
    }

    @Override
    public PayoutMethodView updatePayoutOption(UUID id, Availability availability, List<MobileOperator> operators,
            Long version) {
        PayoutOption option = payoutOptions.findById(id)
                .orElseThrow(() -> ApiException.notFound("Mode de réception introuvable."));
        Versions.check(version, option.getVersion());
        if (availability != null) {
            option.setAvailability(availability);
        }
        if (operators != null) {
            for (MobileOperator operator : operators) {
                if (operator.code() == null || operator.code().isBlank() || operator.label() == null
                        || operator.label().isBlank()) {
                    throw ApiException.validation("operators", "Chaque opérateur doit avoir un code et un libellé.");
                }
            }
            option.setOperators(operators);
        }
        return catalog.toView(payoutOptions.saveAndFlush(option));
    }

    @Override
    public PayoutPointView createPayoutPoint(String country, String name, String city, String address) {
        if (!countries.existsById(country)) {
            throw ApiException.validation("country", "Pays inconnu.");
        }
        return payoutPoints.saveAndFlush(new PayoutPoint(country, name, city, address)).toView();
    }

    private void validate(CollectionPointCommand command) {
        List<FieldIssue> issues = new ArrayList<>();
        if (command.country() == null || !countries.existsById(command.country())) {
            issues.add(FieldIssue.invalid("country", "Pays inconnu."));
        }
        if (command.channel() == null) {
            issues.add(FieldIssue.required("channel"));
        }
        if (command.label() == null || command.label().isBlank() || command.label().length() > 150) {
            issues.add(FieldIssue.invalid("label", "Le libellé est obligatoire (150 caractères au plus)."));
        }
        if (command.availability() == null) {
            issues.add(FieldIssue.required("availability"));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
    }

    private static Map<String, Object> safeDetails(Map<String, Object> details) {
        return details == null ? Map.of() : details;
    }
}
