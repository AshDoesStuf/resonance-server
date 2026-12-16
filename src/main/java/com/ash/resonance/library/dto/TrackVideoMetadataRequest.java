package com.ash.resonance.library.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record TrackVideoMetadataRequest(
        @NotEmpty @Size(max = 50) List<@Valid TrackVideoMetadata> tracks) {

    public record TrackVideoMetadata(
            @NotBlank @Pattern(regexp = "^[a-fA-F0-9]{64}$") String contentHash,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_-]{11}$") String videoId) {
    }
}