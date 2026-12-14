package com.ifrik.collection.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.Availability;
import com.ifrik.collection.MobileOperator;
import com.ifrik.collection.PayoutMethod;
import com.ifrik.shared.persistence.BaseEntity;
import com.ifrik.shared.persistence.JsonMapConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.ColumnTransformer;

@Entity
@Table(name = "payout_option")
class PayoutOption extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 20)
    private PayoutMethod method;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability", nullable = false, length = 20)
    private Availability availability;

    @Convert(converter = JsonMapConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "config", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> config = new LinkedHashMap<>();

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected PayoutOption() {
    }

    String getCountry() {
        return country;
    }

    PayoutMethod getMethod() {
        return method;
    }

    Availability getAvailability() {
        return availability;
    }

    Long getVersion() {
        return version;
    }

    void setAvailability(Availability availability) {
        this.availability = availability;
    }

    /** Opérateurs Mobile Money du pays, rangés dans {@code config.operators}. */
    List<MobileOperator> operators() {
        Object raw = config.get("operators");
        List<MobileOperator> result = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map && map.get("code") != null) {
                    Object label = map.get("label");
                    result.add(new MobileOperator(String.valueOf(map.get("code")),
                            label == null ? String.valueOf(map.get("code")) : String.valueOf(label)));
                }
            }
        }
        return result;
    }

    void setOperators(List<MobileOperator> operators) {
        Map<String, Object> copy = new LinkedHashMap<>(config);
        copy.put("operators", operators.stream()
                .map(o -> Map.<String, Object>of("code", o.code(), "label", o.label())).toList());
        this.config = copy;
    }
}
