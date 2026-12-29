package com.ifrik.transfer.internal;

import com.ifrik.transfer.DepositProofStatus;
import com.ifrik.transfer.TransferStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface TransferRepository extends JpaRepository<Transfer, UUID>, JpaSpecificationExecutor<Transfer> {

    Optional<Transfer> findByIdAndSenderUserId(UUID id, UUID senderUserId);

    Optional<Transfer> findBySenderUserIdAndIdempotencyKey(UUID senderUserId, String idempotencyKey);

    Optional<Transfer> findByReference(String reference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transfer t where t.reference = ?1")
    Optional<Transfer> lockByReference(String reference);

    /** Compte un essai de code de retrait ; renvoie 0 si le nombre maximal est atteint. */
    @Modifying
    @Query(value = "update transfer set pickup_attempts = pickup_attempts + 1 where id = ?1 and pickup_attempts < ?2",
            nativeQuery = true)
    int countPickupAttempt(UUID id, int max);

    @Modifying
    @Query(value = "update transfer set pickup_attempts = 0 where id = ?1", nativeQuery = true)
    int resetPickupAttempts(UUID id);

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

    long countByTransferIdAndType(UUID transferId, TransferLogEntry.Type type);

    @Query("select min(e.createdAt) from TransferLogEntry e where e.transferId = ?1 and e.toStatus = ?2")
    Instant firstReached(UUID transferId, TransferStatus status);
}
