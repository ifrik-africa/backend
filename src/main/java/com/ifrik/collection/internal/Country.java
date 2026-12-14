package com.ifrik.collection.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.CountryView;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "country")
class Country {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "code", length = 2)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "phone_prefix", nullable = false, length = 5)
    private String phonePrefix;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "active", nullable = false)
    private boolean active;

    protected Country() {
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    String getPhonePrefix() {
        return phonePrefix;
    }

    boolean isActive() {
        return active;
    }

    CountryView toView() {
        return new CountryView(code, name, phonePrefix, currency, active);
    }
}
