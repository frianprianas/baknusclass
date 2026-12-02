package com.baknusbelajar.api.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AuthResponse {
    private String token;
    private String role;
    private String email;
    private String name;
    private Long profileId;
    private Long userId;
    private Long kelasId;
    private String namaKelas;
    private String nisn;
    private Boolean isCoAdmin;
}
