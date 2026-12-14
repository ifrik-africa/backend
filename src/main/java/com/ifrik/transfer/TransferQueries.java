package com.ifrik.transfer;

import java.util.List;
import java.util.Map;

/** Lectures pour le tableau de bord opérateur. */
public interface TransferQueries {

    Map<TransferStatus, Long> countByStatus();

    /** File « Dépôts à vérifier » : justificatifs en attente, le plus ancien d'abord. */
    List<DepositQueueItem> oldestPendingDeposits(int limit);

    long countPendingDeposits();
}
