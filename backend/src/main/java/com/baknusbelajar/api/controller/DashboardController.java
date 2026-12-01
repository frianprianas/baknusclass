package com.baknusbelajar.api.controller;

import com.baknusbelajar.api.dto.dashboard.DashboardSummaryDTO;
import com.baknusbelajar.api.repository.UserRepository;
import com.baknusbelajar.api.service.BaknusAttendService;
import com.baknusbelajar.api.service.DashboardService;
import com.baknusbelajar.api.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;
    private final BaknusAttendService baknusAttendService;
    private final UserRepository userRepository;

    @GetMapping("/today-attendance")
    @PreAuthorize("hasAnyRole('SISWA', 'GURU', 'TU', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getTodayAttendance(Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String email = userRepository.findById(userDetails.getId())
                .map(u -> u.getEmail())
                .orElse(userDetails.getUsername());
        return ResponseEntity.ok(baknusAttendService.getTodayAttendance(email));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('TU', 'GURU', 'ADMIN')")
    public ResponseEntity<DashboardSummaryDTO> getSummary(Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        boolean isGuru = userDetails.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_GURU"));
        
        if (isGuru) {
            return ResponseEntity.ok(dashboardService.getGuruSummaryByUserId(userDetails.getId()));
        }
        
        return ResponseEntity.ok(dashboardService.getAdminSummary());
    }
}
