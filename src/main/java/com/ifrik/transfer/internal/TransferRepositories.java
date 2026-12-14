package com.ifrik.transfer.internal;

import com.ifrik.transfer.DepositProofStatus;
import com.ifrik.transfer.TransferStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

interface TransferRepository extends JpaRepository<Transfer, UUID>, JpaSpecificationExecutor<Transfer> {

    Optional<Transfer> findByIdAndSenderUserId(UUID id, UUID senderUserId);

    Optional<Transfer> findBySenderUserIdAndIdempotencyKey(UUID senderUserId, String idempotencyKey);

    @Query(value = "select nextval('transfer_reference_seq')", nativeQuery = true)
    long nextReferenceNumber();

    @Query("select t.status as status, count(t) as total from Transfer t group by t.status")
    List<StatusCount> countGroupedByStatus();

    interface StatusCount {
        TransferStatus getStatus();

        long getTotal();
    }
}

interface DepositProofRepository extends JpaRepository<DepositProof, UUID> {

    List<DepositProof> findByTransferIdOrderBySubmittedAtAsc(UUID transferId);

    Optional<DepositProof> findByTransferIdAndStatus(UUID transferId, DepositProofStatus status);

    Optional<DepositProof> findByTransferIdAndIdempotencyKey(UUID transferId, String idempotencyKey);

    List<DepositProof> findByStatusOrderBySubmittedAtAsc(DepositProofStatus status, Pageable pageable);

    long countByStatus(DepositProofStatus status);
}

interface TransferLogRepository extends JpaRepository<TransferLogEntry, Long> {

    List<TransferLogEntry> findByTransferIdOrderByIdAsc(UUID transferId);

    List<TransferLogEntry> findByTransferIdAndVisibilityOrderByIdAsc(UUID transferId,
            TransferLogEntry.Visibility visibility);

    List<TransferLogEntry> findByTransferIdAndTypeOrderByIdAsc(UUID transferId, TransferLogEntry.Type type);

    @Query("select min(e.createdAt) from TransferLogEntry e where e.transferId = ?1 and e.toStatus = ?2")
    Instant firstReached(UUID transferId, TransferStatus status);
}
