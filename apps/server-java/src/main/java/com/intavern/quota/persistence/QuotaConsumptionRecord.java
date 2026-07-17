package com.intavern.quota.persistence;

public record QuotaConsumptionRecord(long consumed, long reserved, long adjustment) {
}
