package com.ifrik.shared;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Borne la taille des pages et n'accepte le tri que sur des champs autorisés. */
public final class Pagination {

    public static final int MAX_SIZE = 100;

    private Pagination() {
    }

    public static Pageable sanitize(Pageable requested, Set<String> sortableFields, Sort defaultSort) {
        int size = Math.min(Math.max(requested.getPageSize(), 1), MAX_SIZE);
        int page = Math.max(requested.getPageNumber(), 0);
        Sort sort = requested.getSort();
        if (sort.isUnsorted()) {
            return PageRequest.of(page, size, defaultSort);
        }
        for (Sort.Order order : sort) {
            if (!sortableFields.contains(order.getProperty())) {
                throw ApiException.validation("sort", "Tri impossible sur « " + order.getProperty()
                        + " ». Champs autorisés : " + String.join(", ", sortableFields) + ".");
            }
        }
        return PageRequest.of(page, size, sort);
    }
}
