package com.intavern.adventure;

public record GenerationJobClaim(String jobId, String attemptId, String leaseOwner, int deliveryCount) {
}
