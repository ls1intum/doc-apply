package de.tum.cit.aet.core.repository;

import de.tum.cit.aet.core.constants.DataExportState;
import de.tum.cit.aet.core.domain.DataExportRequest;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface DataExportRequestRepository extends DocApplyJpaRepository<DataExportRequest, UUID> {
    Optional<DataExportRequest> findTop1ByUserUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<DataExportRequest> findTop1ByUserUserIdAndStatusInOrderByCreatedAtDesc(UUID userId, Collection<DataExportState> statuses);

    boolean existsByUserUserIdAndStatusIn(UUID userId, Collection<DataExportState> statuses);

    Optional<DataExportRequest> findByDownloadToken(String downloadToken);

    List<DataExportRequest> findAllByStatusOrderByCreatedAtAsc(DataExportState status);

    List<DataExportRequest> findAllByStatusInOrderByCreatedAtAsc(Collection<DataExportState> statuses);

    List<DataExportRequest> findAllByStatusInAndExpiresAtBefore(Collection<DataExportState> statuses, LocalDateTime cutoff);

    List<DataExportRequest> findAllByStatusAndLastModifiedAtBefore(DataExportState status, LocalDateTime cutoff);

    List<DataExportRequest> findAllByUserUserId(UUID userId);

    /**
     * Deletes every export request of the given user.
     *
     * @param userId the user whose requests should be deleted
     */
    @Modifying
    @Query(
        """
            DELETE FROM DataExportRequest d
            WHERE d.user.userId = :userId
        """
    )
    void deleteAllByUserId(@Param("userId") UUID userId);

    @Query("select max(d.lastRequestedAt) from DataExportRequest d where d.user.userId = :userId")
    Optional<LocalDateTime> findLastRequestedAtForUser(@Param("userId") UUID userId);
}
