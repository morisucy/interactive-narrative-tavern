package com.intavern.world.dto;

import jakarta.validation.constraints.Min;

public record WithdrawWorldReviewRequest(@Min(0) int expectedVersion) {
}
