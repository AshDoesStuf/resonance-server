package com.ash.resonance.playlist.dto;

import java.util.List;

public record PlaylistDetailResponse(
        PlaylistResponse playlist,
        List<PlaylistTrackResponse> tracks) {
}
