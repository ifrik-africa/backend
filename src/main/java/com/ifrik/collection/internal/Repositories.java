package com.ifrik.collection.internal;

import com.ifrik.collection.PayoutMethod;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CountryRepository extends JpaRepository<Country, String> {
}

interface CorridorRepository extends JpaRepository<Corridor, UUID> {

    Optional<Corridor> findByOriginCountryAndDestinationCountry(String originCountry, String destinationCountry);
}

interface CollectionPointRepository extends JpaRepository<CollectionPoint, UUID> {

    List<CollectionPoint> findByCountryOrderByDisplayOrderAsc(String country);

    List<CollectionPoint> findAllByOrderByCountryAscDisplayOrderAsc();
}

interface PayoutOptionRepository extends JpaRepository<PayoutOption, UUID> {

    Optional<PayoutOption> findByCountryAndMethod(String country, PayoutMethod method);

    List<PayoutOption> findByCountryOrderByMethodAsc(String country);

    List<PayoutOption> findAllByOrderByCountryAscMethodAsc();
}

interface PayoutPointRepository extends JpaRepository<PayoutPoint, UUID> {

    List<PayoutPoint> findByCountryAndActiveTrueOrderByCityAscNameAsc(String country);
}
