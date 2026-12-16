package com.ash.resonance.playlist.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

/** position null == append to the end. */
public record AddTrackRequest(
        @NotNull UUID trackId,
        @PositiveOrZero Integer position) {
}
