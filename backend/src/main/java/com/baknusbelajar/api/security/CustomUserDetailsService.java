package com.baknusbelajar.api.security;

import com.baknusbelajar.api.entity.Users;
import com.baknusbelajar.api.repository.UserRepository;
import com.baknusbelajar.api.repository.GuruRepository;
import com.baknusbelajar.api.entity.Guru;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final GuruRepository guruRepository;
    private final Map<Long, CachedUser> userCache = new ConcurrentHashMap<>();
    private static final long USER_CACHE_TTL_MS = 30_000L;

    private record CachedUser(CustomUserDetails details, long expiresAt) {}

    @Override
    public UserDetails loadUserByUsername(String emailOrUsername) throws UsernameNotFoundException {
        Users user = userRepository.findByEmail(emailOrUsername)
                .orElseGet(() -> userRepository.findByUsername(emailOrUsername)
                        .orElseThrow(() -> new UsernameNotFoundException(
                                "User not found with email or username: " + emailOrUsername)));

        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new UsernameNotFoundException("User account is disabled: " + emailOrUsername);
        }
        
        boolean isCoAdmin = false;
        if ("GURU".equalsIgnoreCase(user.getRole())) {
            isCoAdmin = guruRepository.findByUserId(user.getId())
                    .map(Guru::getIsCoAdmin)
                    .orElse(false);
        }
        
        return CustomUserDetails.create(user, isCoAdmin);
    }

    public UserDetails loadUserById(Long id) {
        long now = System.currentTimeMillis();
        CachedUser cached = userCache.get(id);
        if (cached != null && cached.expiresAt() > now) {
            return cached.details();
        }

        Users user = userRepository.findById(id).orElseThrow(
                () -> new UsernameNotFoundException("User not found with id: " + id));

        if (!Boolean.TRUE.equals(user.getIsActive())) {
            userCache.remove(id);
            throw new UsernameNotFoundException("User account is disabled with id: " + id);
        }

        boolean isCoAdmin = false;
        if ("GURU".equalsIgnoreCase(user.getRole())) {
            isCoAdmin = guruRepository.findByUserId(user.getId())
                    .map(Guru::getIsCoAdmin)
                    .orElse(false);
        }

        CustomUserDetails details = CustomUserDetails.create(user, isCoAdmin);
        if (userCache.size() > 2000) {
            userCache.clear();
        }
        userCache.put(id, new CachedUser(details, now + USER_CACHE_TTL_MS));
        return details;
    }
}
