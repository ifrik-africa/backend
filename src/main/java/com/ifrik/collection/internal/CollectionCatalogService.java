package com.ifrik.collection.internal;

import com.ifrik.collection.Availability;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.CorridorView;
import com.ifrik.collection.CountryView;
import com.ifrik.collection.DemoNotice;
import com.ifrik.collection.DepositInstructions;
import com.ifrik.collection.Fees;
import com.ifrik.collection.MobileOperator;
import com.ifrik.collection.PayoutMethod;
import com.ifrik.collection.PayoutMethodView;
import com.ifrik.collection.Quote;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.Phones;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class CollectionCatalogService implements CollectionCatalog {

    private static final String DETAILS = "beneficiary.payoutDetails.";

    private final CountryRepository countries;
    private final CorridorRepository corridors;
    private final CollectionPointRepository collectionPoints;
    private final PayoutOptionRepository payoutOptions;
    private final PayoutPointRepository payoutPoints;

    CollectionCatalogService(CountryRepository countries, CorridorRepository corridors,
            CollectionPointRepository collectionPoints, PayoutOptionRepository payoutOptions,
            PayoutPointRepository payoutPoints) {
        this.countries = countries;
        this.corridors = corridors;
        this.collectionPoints = collectionPoints;
        this.payoutOptions = payoutOptions;
        this.payoutPoints = payoutPoints;
    }

    @Override
    public List<CountryView> countries() {
        return countries.findAll().stream().map(Country::toView).toList();
    }

    @Override
    public Optional<CountryView> country(String code) {
        return code == null ? Optional.empty() : countries.findById(code).map(Country::toView);
    }

    @Override
    public List<CorridorView> corridors() {
        return corridors.findAll().stream().map(Corridor::toView).toList();
    }

    @Override
    public Optional<CorridorView> corridor(UUID id) {
        return corridors.findById(id).map(Corridor::toView);
    }

    @Override
    public Quote quote(String originCountry, String destinationCountry, long amountXaf) {
        if (originCountry != null && originCountry.equals(destinationCountry)) {
            throw new ApiException(ErrorCode.SAME_COUNTRY);
        }
        if (amountXaf <= 0) {
            throw new ApiException(ErrorCode.AMOUNT_OUT_OF_RANGE, "Le montant doit être un nombre entier positif.");
        }
        Corridor corridor = corridors.findByOriginCountryAndDestinationCountry(originCountry, destinationCountry)
                .filter(Corridor::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE));
        boolean countriesActive = countries.findById(originCountry).map(Country::isActive).orElse(false)
                && countries.findById(destinationCountry).map(Country::isActive).orElse(false);
        if (!countriesActive) {
            throw new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE);
        }
        long fee = Fees.fee(amountXaf, corridor.getFeeRateBp());
        return new Quote(originCountry, destinationCountry, amountXaf, corridor.getFeeRateBp(), fee,
                Math.addExact(amountXaf, fee), true);
    }

    @Override
    public DepositInstructions depositInstructions(String originCountry) {
        Country country = countries.findById(originCountry)
                .orElseThrow(() -> ApiException.notFound("Pays introuvable."));
        List<CollectionPointView> points = collectionPoints.findByCountryOrderByDisplayOrderAsc(originCountry).stream()
                .map(CollectionPoint::toView).toList();
        return new DepositInstructions(country.getCode(), country.getName(), points, true, DemoNotice.TEXT);
    }

    @Override
    public Optional<CollectionPointView> collectionPoint(UUID id) {
        return id == null ? Optional.empty() : collectionPoints.findById(id).map(CollectionPoint::toView);
    }

    @Override
    public List<PayoutMethodView> payoutMethods(String destinationCountry) {
        return payoutOptions.findByCountryOrderByMethodAsc(destinationCountry).stream().map(this::toView).toList();
    }

    PayoutMethodView toView(PayoutOption option) {
        List<String> fields = switch (option.getMethod()) {
            case BANK_TRANSFER -> List.of("bankName", "accountNumber");
            case CASH_PICKUP -> List.of("payoutPointId");
            case MOBILE_MONEY -> List.of("operator", "walletPhone");
        };
        List<MobileOperator> operators = option.getMethod() == PayoutMethod.MOBILE_MONEY ? option.operators() : List.of();
        var points = option.getMethod() == PayoutMethod.CASH_PICKUP
                ? payoutPoints.findByCountryAndActiveTrueOrderByCityAscNameAsc(option.getCountry()).stream()
                        .map(PayoutPoint::toView).toList()
                : List.<com.ifrik.collection.PayoutPointView>of();
        return new PayoutMethodView(option.getId(), option.getCountry(), option.getMethod(), option.getAvailability(),
                fields, operators, points, option.getVersion());
    }

    @Override
    public Map<String, Object> validatePayout(String destinationCountry, PayoutMethod method,
            Map<String, Object> details) {
        Country country = countries.findById(destinationCountry)
                .orElseThrow(() -> new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE));
        PayoutOption option = method == null ? null
                : payoutOptions.findByCountryAndMethod(destinationCountry, method).orElse(null);
        if (option == null || option.getAvailability() != Availability.AVAILABLE) {
            throw new ApiException(ErrorCode.PAYOUT_METHOD_NOT_AVAILABLE,
                    "Ce mode de réception n'est pas disponible pour le pays de destination (" + country.getName() + ").");
        }
        Map<String, Object> input = details == null ? Map.of() : details;
        List<FieldIssue> issues = new ArrayList<>();
        Map<String, Object> normalized = new LinkedHashMap<>();
        switch (method) {
            case BANK_TRANSFER -> {
                String bankName = text(input, "bankName", 100, issues);
                String accountNumber = text(input, "accountNumber", 50, issues);
                if (accountNumber != null && !accountNumber.matches("[A-Za-z0-9 \\-]+")) {
                    issues.add(FieldIssue.invalid(DETAILS + "accountNumber",
                            "Le numéro de compte ne doit contenir que des lettres, des chiffres, des espaces ou des tirets."));
                }
                normalized.put("bankName", bankName);
                normalized.put("accountNumber", accountNumber);
            }
            case CASH_PICKUP -> {
                String raw = text(input, "payoutPointId", 36, issues);
                if (raw != null) {
                    Optional<PayoutPoint> point = parseUuid(raw).flatMap(payoutPoints::findById)
                            .filter(PayoutPoint::isActive)
                            .filter(p -> p.getCountry().equals(destinationCountry));
                    if (point.isEmpty()) {
                        issues.add(FieldIssue.invalid(DETAILS + "payoutPointId",
                                "Point de retrait inconnu ou inactif dans le pays de destination."));
                    } else {
                        normalized.put("payoutPointId", point.get().getId().toString());
                        normalized.put("payoutPointName", point.get().getName());
                        normalized.put("payoutPointCity", point.get().getCity());
                    }
                }
            }
            case MOBILE_MONEY -> {
                String operator = text(input, "operator", 50, issues);
                if (operator != null) {
                    Optional<MobileOperator> known = option.operators().stream()
                            .filter(o -> o.code().equals(operator)).findFirst();
                    if (known.isEmpty()) {
                        issues.add(FieldIssue.invalid(DETAILS + "operator",
                                "Opérateur Mobile Money inconnu dans le pays de destination."));
                    } else {
                        normalized.put("operator", known.get().code());
                        normalized.put("operatorLabel", known.get().label());
                    }
                }
                String wallet = Phones.normalize(text(input, "walletPhone", 25, issues));
                if (wallet != null) {
                    if (!Phones.isValid(wallet) || !wallet.startsWith(country.getPhonePrefix())) {
                        issues.add(FieldIssue.invalid(DETAILS + "walletPhone",
                                "Numéro Mobile Money invalide : il doit commencer par " + country.getPhonePrefix() + "."));
                    } else {
                        normalized.put("walletPhone", wallet);
                    }
                }
            }
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        return normalized;
    }

    private static String text(Map<String, Object> input, String key, int maxLength, List<FieldIssue> issues) {
        Object value = input.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            issues.add(FieldIssue.required(DETAILS + key));
            return null;
        }
        String s = String.valueOf(value).strip();
        if (s.length() > maxLength) {
            issues.add(FieldIssue.invalid(DETAILS + key, maxLength + " caractères au plus."));
            return null;
        }
        return s;
    }

    private static Optional<UUID> parseUuid(String raw) {
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
