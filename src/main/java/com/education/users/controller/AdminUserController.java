package com.education.users.controller;

import com.education.users.dto.request.AdminUserUpdateRequest;
import com.education.users.dto.response.AdminUserResponse;
import com.education.users.security.CustomUserDetails;
import com.education.users.service.UserAdministrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserAdministrationService userAdministrationService;

    @GetMapping
    public ResponseEntity<List<AdminUserResponse>> getUsers(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(userAdministrationService.getUsers(userDetails));
    }

    @PatchMapping("/{userId}")
    public ResponseEntity<AdminUserResponse> updateUser(
            @PathVariable Long userId,
            @RequestBody AdminUserUpdateRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(userAdministrationService.updateUser(userId, request, userDetails));
    }
}
