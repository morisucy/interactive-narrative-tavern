package com.intavern.quota.persistence;

public record ExpiredReservationRecord(String attemptId, String accountId, String attemptStatus) {
}
