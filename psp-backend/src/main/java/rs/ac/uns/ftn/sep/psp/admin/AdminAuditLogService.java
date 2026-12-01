package rs.ac.uns.ftn.sep.psp.admin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import jakarta.persistence.criteria.Predicate;
import rs.ac.uns.ftn.sep.psp.admin.AdminDtos.AuditLogView;
import rs.ac.uns.ftn.sep.psp.api.ApiException;
import rs.ac.uns.ftn.sep.psp.api.PageResponse;
import rs.ac.uns.ftn.sep.psp.config.DashboardProperties;
import rs.ac.uns.ftn.sep.psp.domain.AuditLog;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.repository.AuditLogRepository;

/** Read-only audit log search for the super admin (PCI DSS 10), newest first. */
@Service
public class AdminAuditLogService {

    private final AuditLogRepository repository;
    private final DashboardProperties dashboard;

    public AdminAuditLogService(AuditLogRepository repository, DashboardProperties dashboard) {
        this.repository = repository;
        this.dashboard = dashboard;
    }

    public PageResponse<AuditLogView> search(Instant from, Instant to, String actor, String action,
            AuditOutcome outcome, Integer page, Integer size) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? dashboard.defaultPageSize() : size;
        if (pageNumber < 0 || pageSize < 1 || pageSize > dashboard.maxPageSize()) {
            throw ApiException.badRequest("Neispravna stranica ili veličina stranice (najviše " + dashboard.maxPageSize() + ")");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("Početak perioda mora biti pre kraja");
        }
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            if (actor != null && !actor.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("actor")),
                        "%" + escape(actor.trim().toLowerCase(Locale.ROOT)) + "%", '\\'));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(root.get("action"), action.trim()));
            }
            if (outcome != null) {
                predicates.add(cb.equal(root.get("outcome"), outcome));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        PageRequest pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(repository.findAll(spec, pageable), a -> new AuditLogView(a.getId(),
                a.getCreatedAt(), a.getActor(), a.getAction(), a.getEntityType(), a.getEntityId(), a.getOutcome(),
                a.getCorrelationId(), a.getDetails()));
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
