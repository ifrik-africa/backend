package com.ifrik.collection.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.PayoutPointView;
import com.ifrik.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "payout_point")
class PayoutPoint extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "address", nullable = false, length = 200)
    private String address;

    @Column(name = "active", nullable = false)
    private boolean active;

    protected PayoutPoint() {
    }

    PayoutPoint(String country, String name, String city, String address) {
        super(UUID.randomUUID());
        this.country = country;
        this.name = name;
        this.city = city;
        this.address = address;
        this.active = true;
    }

    String getCountry() {
        return country;
    }

    String getName() {
        return name;
    }

    String getCity() {
        return city;
    }

    boolean isActive() {
        return active;
    }

    PayoutPointView toView() {
        return new PayoutPointView(getId(), country, name, city, address, active);
    }
}
