package com.ifrik.wallet.internal;

import com.ifrik.shared.Pagination;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class WalletPaging {

    private WalletPaging() {
    }

    static Pageable newestFirst(Pageable p) {
        return Pagination.sanitize(p, Set.of("createdAt"), Sort.by(Sort.Order.desc("createdAt")));
    }

    /** Un relevé a un ordre fixe : le tri demandé est ignoré. */
    static Pageable unsorted(Pageable p) {
        return Pagination.sanitize(PageRequest.of(p.getPageNumber(), p.getPageSize()), Set.of(), Sort.unsorted());
    }
}
