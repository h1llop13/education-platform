package com.education.courses.controller;

import com.education.courses.service.InvitationService;
import com.education.users.security.CustomUserDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invitations")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    public record AcceptInvitationRequest(@NotBlank @Size(max = 100) String token) {}

    @PostMapping("/accept")
    public ResponseEntity<Void> acceptInvitation(
            @Valid @RequestBody AcceptInvitationRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        invitationService.acceptInvitation(request.token(), userDetails);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{token}/accept")
    public ResponseEntity<Void> acceptInvitation(
            @PathVariable("token") String token,
            @AuthenticationPrincipal CustomUserDetails userDetails) {

        invitationService.acceptInvitation(token, userDetails);
        return ResponseEntity.ok().build();
    }
}
