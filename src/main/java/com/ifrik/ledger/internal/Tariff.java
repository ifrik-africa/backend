package com.ifrik.ledger.internal;

import com.ifrik.ledger.Charge;
import com.ifrik.ledger.TariffUpdate;
import com.ifrik.ledger.TariffView;
import com.ifrik.ledger.Tariffs.Commissions;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "uv_tariff")
class Tariff extends AuditedEntity {

    private static final long BASIS_POINTS = 10_000L;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country", nullable = false, updatable = false, length = 2)
    private String country;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 30)
    private UvOperationType type;

    @Column(name = "min_amount_xaf", nullable = false)
    private long minAmountXaf;

    @Column(name = "max_amount_xaf", nullable = false)
    private long maxAmountXaf;

    @Column(name = "fee_rate_bp", nullable = false)
    private int feeRateBp;

    @Column(name = "fee_min_xaf", nullable = false)
    private long feeMinXaf;

    @Column(name = "fee_max_xaf", nullable = false)
    private long feeMaxXaf;

    @Column(name = "tax_rate_bp", nullable = false)
    private int taxRateBp;

    @Column(name = "tax_flat_xaf", nullable = false)
    private long taxFlatXaf;

    @Column(name = "agent_commission_bp", nullable = false)
    private int agentCommissionBp;

    @Column(name = "super_partner_commission_bp", nullable = false)
    private int superPartnerCommissionBp;

    protected Tariff() {
    }

    void update(TariffUpdate u) {
        minAmountXaf = u.minAmountXaf();
        maxAmountXaf = u.maxAmountXaf();
        feeRateBp = u.feeRateBp();
        feeMinXaf = u.feeMinXaf();
        feeMaxXaf = u.feeMaxXaf();
        taxRateBp = u.taxRateBp();
        taxFlatXaf = u.taxFlatXaf();
        agentCommissionBp = u.agentCommissionBp();
        superPartnerCommissionBp = u.superPartnerCommissionBp();
    }

    boolean accepts(long amount) {
        return amount >= minAmountXaf && amount <= maxAmountXaf;
    }

    /** Frais arrondis au franc supérieur puis bornés ; un taux à 0 veut dire gratuit. */
    Charge charge(long amount) {
        long fee = feeRateBp == 0 ? 0 : Math.clamp(roundUp(amount, feeRateBp), feeMinXaf, feeMaxXaf);
        return new Charge(amount, fee, roundUp(amount, taxRateBp) + taxFlatXaf);
    }

    Commissions commissions(long amount) {
        return new Commissions(amount * agentCommissionBp / BASIS_POINTS,
                amount * superPartnerCommissionBp / BASIS_POINTS);
    }

    private static long roundUp(long amount, int rateBp) {
        return Math.ceilDiv(amount * rateBp, BASIS_POINTS);
    }

    long minAmountXaf() {
        return minAmountXaf;
    }

    long maxAmountXaf() {
        return maxAmountXaf;
    }

    TariffView view() {
        return new TariffView(getId(), country, type, minAmountXaf, maxAmountXaf, feeRateBp, feeMinXaf, feeMaxXaf,
                taxRateBp, taxFlatXaf, agentCommissionBp, superPartnerCommissionBp, getVersion());
    }
}
