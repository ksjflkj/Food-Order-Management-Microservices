package com.foodorder.common.result;

/**
 * Outcome of a state-changing remote operation.
 *
 * <p>This metadata is intentionally separate from {@code Result.data} so existing
 * response payloads remain wire-compatible while financial callers gain an
 * explicit distinction between confirmed rejection and an unknown outcome.
 */
public enum OutcomeStatus {
    SUCCESS,
    CONFIRMED_FAILURE,
    UNKNOWN
}
