package gr.aueb.cf.eduapp.repository;

import gr.aueb.cf.eduapp.model.AuditLog;
import org.springframework.data.repository.Repository;

public interface AuditLogRepository extends Repository<AuditLog, Long> {   // we prefer Repository over JpaRepository in this case because we DO NOt need the whole crud(and more) palette of Jpa,
                                                                          // as this could potentially undermine the strictness and safety of this table that we have already implemented. Therefore, we extend Repository<T, ID> and we state exactly which actions we allow!!!

    AuditLog save (AuditLog auditLog);
}
