package com.ash.resonance.library;

import com.ash.resonance.storage.FileStorageService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class TrackArtworkService {

    private static final int MAX_ARTWORK_BYTES = 2 * 1024 * 1024;
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final MediaFileRepository mediaFileRepository;
    private final FileStorageService storage;

    public TrackArtworkService(MediaFileRepository mediaFileRepository, FileStorageService storage) {
        this.mediaFileRepository = mediaFileRepository;
        this.storage = storage;
    }

    public UUID storeArtwork(byte[] artworkBytes, String mimeType) {
        String hash;
        try {
            hash = java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(artworkBytes));
        } catch (Exception e) {
            return null;
        }

        Optional<MediaFile> existingArt = mediaFileRepository.findByContentHash(hash);
        if (existingArt.isPresent()) {
            return existingArt.get().getId();
        }

        String extension = storage.imageExtensionFor(mimeType);
        String relativePath = storage.relativeArtworkPath(hash, extension);
        try {
            storage.writeIfAbsent(artworkBytes, relativePath);
        } catch (IOException e) {
            return null;
        }

        try {
            return mediaFileRepository.saveAndFlush(
                    new MediaFile(hash, artworkBytes.length, mimeType, relativePath)).getId();
        } catch (DataIntegrityViolationException raceLost) {
            return mediaFileRepository.findByContentHash(hash).map(MediaFile::getId).orElse(null);
        }
    }

    public UUID cacheYoutubeArtwork(String videoId) {
        if (videoId == null || !videoId.matches("[A-Za-z0-9_-]{11}")) {
            return null;
        }

        UUID artworkId = fetchYoutubeThumbnail(videoId, "maxresdefault");
        return artworkId != null ? artworkId : fetchYoutubeThumbnail(videoId, "hqdefault");
    }

    private UUID fetchYoutubeThumbnail(String videoId, String quality) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://i.ytimg.com/vi/" + videoId + "/" + quality + ".jpg"))
                .timeout(Duration.ofSeconds(4))
                .header("Accept", "image/jpeg")
                .GET()
                .build();

        try {
            HttpResponse<InputStream> response = HTTP_CLIENT.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return null;
                }

                String mimeType = response.headers().firstValue("Content-Type")
                        .orElse("")
                        .split(";", 2)[0]
                        .toLowerCase(Locale.ROOT);
                if (!mimeType.equals("image/jpeg") && !mimeType.equals("image/png")
                        && !mimeType.equals("image/webp")) {
                    return null;
                }

                byte[] artwork = body.readNBytes(MAX_ARTWORK_BYTES + 1);
                if (artwork.length > MAX_ARTWORK_BYTES) {
                    return null;
                }
                return storeArtwork(artwork, mimeType);
            }
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}