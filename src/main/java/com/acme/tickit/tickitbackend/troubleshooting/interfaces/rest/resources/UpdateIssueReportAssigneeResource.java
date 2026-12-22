package com.acme.tickit.tickitbackend.troubleshooting.interfaces.rest.resources;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record UpdateIssueReportAssigneeResource(UUID assigneeId) {
    public static UpdateIssueReportAssigneeResource fromJson(JsonNode body) {
        var value = body.path("assigneeId");
        if (value.isNull()) {
            return new UpdateIssueReportAssigneeResource(null);
        }
        if (!value.isString()) {
            throw new IllegalArgumentException("Expected assigneeId to be a UUID or explicit null");
        }
        var assigneeId = UUID.fromString(value.stringValue());
        if (!assigneeId.toString().equalsIgnoreCase(value.stringValue())) {
            throw new IllegalArgumentException("Expected a canonical assignee UUID");
        }
        return new UpdateIssueReportAssigneeResource(assigneeId);
    }
}
