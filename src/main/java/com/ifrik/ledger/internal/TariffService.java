package com.ifrik.ledger.internal;

import com.ifrik.ledger.Charge;
import com.ifrik.ledger.TariffUpdate;
import com.ifrik.ledger.TariffView;
import com.ifrik.ledger.Tariffs;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Versions;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class TariffService implements Tariffs {

    private final TariffRepository tariffs;

    TariffService(TariffRepository tariffs) {
        this.tariffs = tariffs;
    }

    @Override
    public Charge charge(String country, UvOperationType type, Long amountXaf) {
        Tariff tariff = load(country, type);
        if (amountXaf == null || !tariff.accepts(amountXaf)) {
            throw new ApiException(ErrorCode.AMOUNT_OUT_OF_RANGE, "Le montant doit être compris entre "
                    + tariff.minAmountXaf() + " et " + tariff.maxAmountXaf() + " XAF.");
        }
        return tariff.charge(amountXaf);
    }

    @Override
    public Commissions commissions(String country, UvOperationType type, long amountXaf) {
        return load(country, type).commissions(amountXaf);
    }

    @Override
    public List<TariffView> all() {
        return tariffs.findAllByOrderByCountryAscTypeAsc().stream().map(Tariff::view).toList();
    }

    @Override
    @Transactional
    public TariffView update(UUID id, TariffUpdate update) {
        Tariff tariff = tariffs.findById(id).orElseThrow(() -> ApiException.notFound("Barème introuvable."));
        Versions.check(update.version(), tariff.getVersion());
        if (update.maxAmountXaf() < update.minAmountXaf()) {
            throw ApiException.validation("maxAmountXaf", "Le maximum doit dépasser le minimum.");
        }
        if (update.feeMaxXaf() < update.feeMinXaf()) {
            throw ApiException.validation("feeMaxXaf", "Le maximum doit dépasser le minimum.");
        }
        tariff.update(update);
        return tariffs.saveAndFlush(tariff).view();
    }

    private Tariff load(String country, UvOperationType type) {
        return tariffs.findByCountryAndType(country, type)
                .orElseThrow(() -> new IllegalStateException("Barème absent : " + country + " " + type));
    }
}
