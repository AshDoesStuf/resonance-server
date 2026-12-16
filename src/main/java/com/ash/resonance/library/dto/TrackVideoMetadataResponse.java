package com.ash.resonance.library.dto;

public record TrackVideoMetadataResponse(
        int tracksUpdated,
        int tracksSkipped,
        int artworkCached) {
}