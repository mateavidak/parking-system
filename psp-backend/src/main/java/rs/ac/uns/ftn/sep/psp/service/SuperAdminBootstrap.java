package rs.ac.uns.ftn.sep.psp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.config.SecurityProperties;
import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.domain.UserRole;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;

/**
 * Creates the super admin on startup if it does not exist (all profiles, idempotent, Z6). The initial
 * password comes from SUPER_ADMIN_INITIAL_PASSWORD and must be changed on the first login.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SuperAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);
    private static final String SYSTEM = "system";

    private final PspUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;
    private final AuditService auditService;

    public SuperAdminBootstrap(PspUserRepository userRepository, PasswordEncoder passwordEncoder,
            SecurityProperties properties, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Override
    public void run(ApplicationArguments args) {
        SecurityProperties.SuperAdmin admin = properties.superAdmin();
        if (userRepository.existsByUsername(admin.username())) {
            return;
        }
        PspUser user = new PspUser();
        user.setUsername(admin.username());
        user.setEmail(admin.email());
        user.setPasswordHash(passwordEncoder.encode(admin.initialPassword()));
        user.setRole(UserRole.SUPER_ADMIN);
        user.setMustChangePassword(true);
        user = userRepository.save(user);
        log.info("Super admin '{}' created; password change is required on first login", admin.username());
        auditService.success(SYSTEM, AuditActions.SUPER_ADMIN_BOOTSTRAP, AuditActions.ENTITY_USER, user.getId(),
                "username=" + admin.username());
    }
}
