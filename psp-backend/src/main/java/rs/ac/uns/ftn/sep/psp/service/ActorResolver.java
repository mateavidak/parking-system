package rs.ac.uns.ftn.sep.psp.service;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import rs.ac.uns.ftn.sep.psp.domain.PspUser;
import rs.ac.uns.ftn.sep.psp.repository.PspUserRepository;

/** Resolves the audit actor (username) of a dashboard request from its JWT. */
@Component
public class ActorResolver {

    private final PspUserRepository userRepository;

    public ActorResolver(PspUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public String actor(Jwt jwt) {
        String subject = jwt.getSubject();
        try {
            return userRepository.findById(UUID.fromString(subject)).map(PspUser::getUsername).orElse(subject);
        } catch (IllegalArgumentException ex) {
            return subject;
        }
    }
}
