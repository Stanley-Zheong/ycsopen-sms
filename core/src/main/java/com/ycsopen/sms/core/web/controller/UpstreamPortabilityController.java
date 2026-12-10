package com.ycsopen.sms.core.web.controller;

import com.ycsopen.sms.core.service.delivery.PortabilityParseTaskService;
import com.ycsopen.sms.core.web.dto.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/console/number-attribution/upstream-portability")
public class UpstreamPortabilityController {
    private final PortabilityParseTaskService tasks;

    public UpstreamPortabilityController(PortabilityParseTaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','FINANCE') and hasAuthority('number-attribution:upstream-portability')")
    public ApiResponse<List<PortabilityParseTaskService.PortabilityResultRow>> recent() {
        return ApiResponse.ok(tasks.recent());
    }
}
