package com.ash.resonance.playlist.dto;

import jakarta.validation.constraints.Size;

/** Both fields optional — null means "leave unchanged". */
public record UpdatePlaylistRequest(
        @Size(max = 200) String name,
        @Size(max = 2000) String description) {
}
