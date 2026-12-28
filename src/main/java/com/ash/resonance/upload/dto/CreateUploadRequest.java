package com.ash.resonance.upload.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

public record CreateUploadRequest(
		@Positive long declaredSize,
		@NotBlank @Size(min = 64, max = 64) String declaredHash, // SHA-256 hex, client-computed
		@NotBlank String mimeType,
		@NotBlank String title,
		String artist,
		String album, String videoId,
		@Pattern(regexp = "^[a-zA-Z0-9]{1,10}$") String extension,
		// Set when the file was retagged: the hash the library identifies it by
		@Pattern(regexp = "^[a-fA-F0-9]{64}$") String originalHash) {
}
