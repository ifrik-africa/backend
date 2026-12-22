package com.ifrik.agency.internal;

import com.ifrik.shared.Pagination;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class AgencyPaging {

    private AgencyPaging() {
    }

    static Pageable newestFirst(Pageable p) {
        return Pagination.sanitize(p, Set.of("createdAt", "amountXaf"), Sort.by(Sort.Order.desc("createdAt")));
    }

    static Pageable oldestFirst(Pageable p) {
        return Pagination.sanitize(p, Set.of("createdAt", "amountXaf"), Sort.by(Sort.Order.asc("createdAt")));
    }

    /** Le relevé a un ordre fixe : le tri demandé est ignoré. */
    static Pageable unsorted(Pageable p) {
        return Pagination.sanitize(PageRequest.of(p.getPageNumber(), p.getPageSize()), Set.of(), Sort.unsorted());
    }
}
