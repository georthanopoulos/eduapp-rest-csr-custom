package gr.aueb.cf.eduapp.model;

import gr.aueb.cf.eduapp.core.enums.AuditAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;


@Entity
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor
@Getter
@Table(name = "audit_logs")
public class AuditLog {                                                // This is an "Append-Only" class

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = false, nullable = false, updatable = false)               // Note that: columnDefinition = "BINARY(16)" is missing as we work with PostgreSQL and not with MYSQL DB. In PostgreSQL the column is of UUID type and hibernate handles the way to correspond it.
    private UUID actorUuid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AuditAction actionPerformed;

    @Column(unique = false, nullable = false, updatable = false)
    private UUID targetUuid;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "TIMESTAMPTZ")
    private Instant createdAt;

    public AuditLog(UUID actorUuid, AuditAction actionPerformed, UUID targetUuid) {
        this.actorUuid = actorUuid;
        this.actionPerformed = actionPerformed;
        this.targetUuid = targetUuid;
    }
}

