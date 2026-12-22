package com.ifrik.ledger.internal;

import com.ifrik.ledger.UvOperationType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface TariffRepository extends JpaRepository<Tariff, UUID> {

    Optional<Tariff> findByCountryAndType(String country, UvOperationType type);

    List<Tariff> findAllByOrderByCountryAscTypeAsc();
}
