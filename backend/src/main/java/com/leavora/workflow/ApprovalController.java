package com.leavora.workflow;

import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvals")
class ApprovalController {
    private final WorkflowEngine engine;

    ApprovalController(WorkflowEngine engine) {
        this.engine = engine;
    }

    record DecisionRequest(@Size(max = 1000) String comment) {
    }

    @GetMapping
    List<WorkflowEngine.PendingApproval> pending(@AuthenticationPrincipal Jwt jwt) {
        return engine.pendingFor(Tenant.companyId(jwt), Tenant.userId(jwt));
    }

    @PostMapping("/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                 @Valid @RequestBody(required = false) DecisionRequest body) {
        decide(jwt, id, WorkflowEngine.Decision.APPROVED, body);
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                @Valid @RequestBody(required = false) DecisionRequest body) {
        decide(jwt, id, WorkflowEngine.Decision.REJECTED, body);
    }

    private void decide(Jwt jwt, UUID id, WorkflowEngine.Decision decision, DecisionRequest body) {
        engine.decide(Tenant.companyId(jwt), Tenant.userId(jwt), id, decision, body == null ? null : body.comment());
    }
}
