package com.ifrik.collection.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.CorridorView;
import com.ifrik.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "corridor")
class Corridor extends BaseEntity {

    static final int DEFAULT_FEE_RATE_BP = 150;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "origin_country", nullable = false, length = 2)
    private String originCountry;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "destination_country", nullable = false, length = 2)
    private String destinationCountry;

    @Column(name = "fee_rate_bp", nullable = false)
    private int feeRateBp;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected Corridor() {
    }

    String getOriginCountry() {
        return originCountry;
    }

    String getDestinationCountry() {
        return destinationCountry;
    }

    int getFeeRateBp() {
        return feeRateBp;
    }

    boolean isActive() {
        return active;
    }

    Long getVersion() {
        return version;
    }

    void update(Integer feeRateBp, Boolean active) {
        if (feeRateBp != null) {
            this.feeRateBp = feeRateBp;
        }
        if (active != null) {
            this.active = active;
        }
    }

    CorridorView toView() {
        return new CorridorView(getId(), originCountry, destinationCountry, feeRateBp, active, version);
    }
}
