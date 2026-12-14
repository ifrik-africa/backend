package com.ifrik.collection.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.collection.Availability;
import com.ifrik.collection.CollectionChannel;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.DemoNotice;
import com.ifrik.shared.persistence.BaseEntity;
import com.ifrik.shared.persistence.JsonMapConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

@Entity
@Table(name = "collection_point")
class CollectionPoint extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private CollectionChannel channel;

    @Column(name = "label", nullable = false, length = 150)
    private String label;

    @Convert(converter = JsonMapConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "details", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> details = new LinkedHashMap<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "availability", nullable = false, length = 20)
    private Availability availability;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected CollectionPoint() {
    }

    CollectionPoint(String country, CollectionChannel channel, String label, Map<String, Object> details,
            Availability availability, int displayOrder) {
        super(UUID.randomUUID());
        this.country = country;
        this.channel = channel;
        this.label = label;
        this.details = new LinkedHashMap<>(details);
        this.availability = availability;
        this.displayOrder = displayOrder;
    }

    void update(CollectionChannel channel, String label, Map<String, Object> details, Availability availability,
            int displayOrder) {
        this.channel = channel;
        this.label = label;
        this.details = new LinkedHashMap<>(details);
        this.availability = availability;
        this.displayOrder = displayOrder;
    }

    String getCountry() {
        return country;
    }

    Long getVersion() {
        return version;
    }

    CollectionPointView toView() {
        return new CollectionPointView(getId(), country, channel, label, Map.copyOf(details), availability,
                displayOrder, true, DemoNotice.TEXT, version);
    }
}
