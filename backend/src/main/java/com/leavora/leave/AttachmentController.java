package com.leavora.leave;

import com.leavora.security.Tenant;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
class AttachmentController {
    private final AttachmentService attachments;

    AttachmentController(AttachmentService attachments) {
        this.attachments = attachments;
    }

    @PostMapping(path = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AttachmentService.Attachment upload(@AuthenticationPrincipal Jwt jwt, @RequestPart("file") MultipartFile file) {
        return attachments.store(Tenant.companyId(jwt), Tenant.userId(jwt), file);
    }

    @GetMapping("/attachments/{id}")
    ResponseEntity<Resource> download(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        var file = attachments.download(Tenant.companyId(jwt), Tenant.userId(jwt), isHr(jwt), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }

    @GetMapping("/leave-requests/{request}/attachments")
    List<AttachmentService.Attachment> of(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID request) {
        return attachments.of(Tenant.companyId(jwt), Tenant.userId(jwt), isHr(jwt), request);
    }

    private static boolean isHr(Jwt jwt) {
        return jwt.getClaimAsStringList("roles").contains("HR");
    }
}
