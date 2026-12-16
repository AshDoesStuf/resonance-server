import { state } from "../state.js";
import { dom } from "../dom.js";
import {
  formatDuration,
  getTrackTitle,
  getTrackArtist,
} from "../utils/format.js";
import { escapeHtml } from "../utils/html.js";
import { loadArtwork } from "./library.js";
import { renderQueue } from "./queue.js";

let playerAmbientGeneration = 0;
let trackTransitionGeneration = 0;

export function setPlayerEnabled(enabled) {
  dom.player.classList.toggle("is-disabled", !enabled);
  [
    dom.previousButton,
    dom.playButton,
    dom.nextButton,
    dom.playerArtwork,
    dom.seekBar,
    dom.volumeButton,
    dom.volumeSlider,
  ].forEach((element) => {
    if (element) element.disabled = !enabled;
  });
}

export function updatePlayerUI(track) {
  trackTransitionGeneration++;
  dom.player.classList.remove("is-track-transitioning");
  dom.playerTitle.textContent = getTrackTitle(track);
  dom.playerArtist.textContent = getTrackArtist(track);
  setPlayerArtwork(track);
  renderQueue();
}

export async function transitionPlayerUI(track) {
  const generation = ++trackTransitionGeneration;

  if (
    !dom.player.classList.contains("is-expanded") ||
    window.matchMedia("(prefers-reduced-motion: reduce)").matches
  ) {
    updatePlayerUI(track);
    return;
  }

  dom.player.classList.add("is-track-transitioning");
  await waitForTrackInfoFade();

  if (generation !== trackTransitionGeneration) return;

  dom.playerTitle.textContent = getTrackTitle(track);
  dom.playerArtist.textContent = getTrackArtist(track);
  setPlayerArtwork(track, { resetPlaceholder: true });
  renderQueue();

  requestAnimationFrame(() => {
    if (generation === trackTransitionGeneration) {
      dom.player.classList.remove("is-track-transitioning");
    }
  });
}

function waitForTrackInfoFade() {
  return new Promise((resolve) => {
    let timeout;
    const finish = () => {
      window.clearTimeout(timeout);
      dom.playerTrackInfo.removeEventListener("transitionend", onTransitionEnd);
      resolve();
    };
    const onTransitionEnd = (event) => {
      if (event.target === dom.playerTrackInfo && event.propertyName === "opacity") {
        finish();
      }
    };

    dom.playerTrackInfo.addEventListener("transitionend", onTransitionEnd);
    timeout = window.setTimeout(finish, 280);
  });
}

export function setPlayerArtwork(track, { resetPlaceholder = false } = {}) {
  const generation = setPlayerAmbientFromTrack(track);
  dom.player.classList.remove("has-artwork-backdrop");
  dom.playerBackdropImage.removeAttribute("src");
  dom.playerBackdropImage.onload = null;
  dom.playerBackdropImage.onerror = null;

  if (track?.id) {
    dom.playerArtwork.dataset.trackId = String(track.id);
    if (resetPlaceholder) {
      dom.playerArtwork.innerHTML = `
        <span class="material-symbols-outlined" aria-hidden="true">music_note</span>
      `;
    }
    loadArtwork(track.id, dom.playerArtwork, "").then((url) => {
      if (!url || generation !== playerAmbientGeneration) return;
      dom.playerBackdropImage.onload = () => {
        if (generation === playerAmbientGeneration) {
          dom.player.classList.add("has-artwork-backdrop");
        }
      };
      dom.playerBackdropImage.onerror = () => {
        if (generation === playerAmbientGeneration) {
          dom.player.classList.remove("has-artwork-backdrop");
        }
      };
      dom.playerBackdropImage.src = url;
      if (
        dom.playerBackdropImage.complete &&
        dom.playerBackdropImage.naturalWidth > 0
      ) {
        dom.player.classList.add("has-artwork-backdrop");
      }
      updatePlayerAmbientFromArtwork(url, generation);
    });
    return;
  }

  delete dom.playerArtwork.dataset.trackId;
  dom.playerArtwork.innerHTML = `
    <span class="material-symbols-outlined" aria-hidden="true">music_note</span>
  `;
}

function setPlayerAmbientFromTrack(track) {
  const source = `${getTrackTitle(track)}|${getTrackArtist(track)}`;
  let hash = 2166136261;

  for (let index = 0; index < source.length; index++) {
    hash = Math.imul(hash ^ source.charCodeAt(index), 16777619);
  }

  const hue = (hash >>> 0) % 360;
  const secondHue = (hue + 38 + ((hash >>> 8) % 42)) % 360;
  const saturation = 58 + ((hash >>> 16) % 16);
  const generation = ++playerAmbientGeneration;

  dom.player.style.setProperty("--player-glow-primary", `hsl(${hue} ${saturation}% 48%)`);
  dom.player.style.setProperty("--player-glow-secondary", `hsl(${secondHue} ${saturation}% 54%)`);
  return generation;
}

async function updatePlayerAmbientFromArtwork(url, generation) {
  const palette = await sampleArtworkPalette(url);
  if (!palette || generation !== playerAmbientGeneration) return;
  dom.player.style.setProperty("--player-glow-primary", palette[0]);
  dom.player.style.setProperty("--player-glow-secondary", palette[1]);
}

function sampleArtworkPalette(url) {
    return new Promise((resolve) => {
      const image = new Image();

      image.onerror = () => resolve(null);
      image.onload = () => {
        const canvas = document.createElement("canvas");
        canvas.width = 40;
        canvas.height = 40;

        const context = canvas.getContext("2d", { willReadFrequently: true });
        if (!context) {
          resolve(null);
          return;
        }

        try {
          context.drawImage(image, 0, 0, canvas.width, canvas.height);
          const pixels = context.getImageData(0, 0, canvas.width, canvas.height).data;
          const samples = [];
          let totalAlpha = 0;
          let weightedLightness = 0;
          let chromaticWeight = 0;

          for (let index = 0; index < pixels.length; index += 4) {
            const alpha = pixels[index + 3] / 255;
            if (alpha <= 0.05) continue;

            const red = pixels[index];
            const green = pixels[index + 1];
            const blue = pixels[index + 2];
            const lab = rgbToLab(red, green, blue);
            const chroma = Math.hypot(lab.a, lab.b);
            const lightnessWeight = Math.max(0.2, 1 - Math.abs(lab.l - 55) / 80);
            const weight = alpha * lightnessWeight * (0.25 + 0.75 * Math.min(chroma / 55, 1));

            samples.push({ red, green, blue, lab, weight });
            totalAlpha += alpha;
            weightedLightness += lab.l * alpha;
            chromaticWeight += alpha * Math.min(chroma / 35, 1);
          }

          if (!samples.length) {
            resolve(null);
          } else if (chromaticWeight / totalAlpha < 0.12) {
            resolve(neutralArtworkPalette(weightedLightness / totalAlpha));
          } else {
            resolve(clusterArtworkPalette(samples));
          }
        } catch {
          resolve(null);
        }
      };

      image.src = url;
    });
  }

  function clusterArtworkPalette(samples) {
    const totalWeight = samples.reduce((sum, sample) => sum + sample.weight, 0);
    const average = samples.reduce(
      (result, sample) => {
        result.l += sample.lab.l * sample.weight;
        result.a += sample.lab.a * sample.weight;
        result.b += sample.lab.b * sample.weight;
        return result;
      },
      { l: 0, a: 0, b: 0 },
    );
    average.l /= totalWeight;
    average.a /= totalWeight;
    average.b /= totalWeight;

    const secondSeed = samples.reduce((farthest, sample) => {
      const distance = labDistanceSquared(sample.lab, average) * sample.weight;
      return distance > farthest.distance
        ? { lab: sample.lab, distance }
        : farthest;
    }, { lab: average, distance: -1 }).lab;
    const centers = [average, { ...secondSeed }];
    let clusters = [];

    for (let iteration = 0; iteration < 5; iteration++) {
      clusters = centers.map(() => ({
        l: 0,
        a: 0,
        b: 0,
        red: 0,
        green: 0,
        blue: 0,
        weight: 0,
      }));

      for (const sample of samples) {
        const clusterIndex = labDistanceSquared(sample.lab, centers[0]) <=
          labDistanceSquared(sample.lab, centers[1]) ? 0 : 1;
        const cluster = clusters[clusterIndex];
        cluster.l += sample.lab.l * sample.weight;
        cluster.a += sample.lab.a * sample.weight;
        cluster.b += sample.lab.b * sample.weight;
        cluster.red += sample.red * sample.weight;
        cluster.green += sample.green * sample.weight;
        cluster.blue += sample.blue * sample.weight;
        cluster.weight += sample.weight;
      }

      clusters.forEach((cluster, index) => {
        if (cluster.weight) {
          centers[index] = {
            l: cluster.l / cluster.weight,
            a: cluster.a / cluster.weight,
            b: cluster.b / cluster.weight,
          };
        }
      });
    }

    clusters.forEach((cluster) => {
      if (!cluster.weight) return;
      cluster.l /= cluster.weight;
      cluster.a /= cluster.weight;
      cluster.b /= cluster.weight;
    });
    clusters.sort((left, right) => right.weight - left.weight);
    const primary = clusters[0];
    const secondary = clusters[1];
    const primaryColor = averageClusterColor(primary);

    if (!secondary.weight || labDistanceSquared(primary, secondary) < 225) {
      const chroma = Math.hypot(primary.a, primary.b);
      if (chroma < 10) return neutralArtworkPalette(primary.l);

      const angle = Math.atan2(primary.b, primary.a) + (42 * Math.PI) / 180;
      return [primaryColor, labToCssColor({
        l: primary.l,
        a: chroma * Math.cos(angle),
        b: chroma * Math.sin(angle),
      })];
    }

    return [primaryColor, averageClusterColor(secondary)];
  }

  function rgbToLab(red, green, blue) {
    const linearize = (value) => {
      value /= 255;
      return value <= 0.04045
        ? value / 12.92
        : ((value + 0.055) / 1.055) ** 2.4;
    };
    const r = linearize(red);
    const g = linearize(green);
    const b = linearize(blue);
    const x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047;
    const y = 0.2126729 * r + 0.7151522 * g + 0.072175 * b;
    const z = (0.0193339 * r + 0.119192 * g + 0.9503041 * b) / 1.08883;
    const pivot = (value) => value > 0.008856
      ? Math.cbrt(value)
      : 7.787 * value + 16 / 116;
    const fx = pivot(x);
    const fy = pivot(y);
    const fz = pivot(z);

    return {
      l: 116 * fy - 16,
      a: 500 * (fx - fy),
      b: 200 * (fy - fz),
    };
  }

  function labDistanceSquared(left, right) {
    return (left.l - right.l) ** 2 + (left.a - right.a) ** 2 + (left.b - right.b) ** 2;
  }

  function averageClusterColor(cluster) {
    return `rgb(${Math.round(cluster.red / cluster.weight)} ${Math.round(cluster.green / cluster.weight)} ${Math.round(cluster.blue / cluster.weight)})`;
  }

  function labToCssColor(lab) {
    const fy = (lab.l + 16) / 116;
    const fx = lab.a / 500 + fy;
    const fz = fy - lab.b / 200;
    const inversePivot = (value) => {
      const cubed = value ** 3;
      return cubed > 0.008856 ? cubed : (value - 16 / 116) / 7.787;
    };
    const x = 0.95047 * inversePivot(fx);
    const y = inversePivot(fy);
    const z = 1.08883 * inversePivot(fz);
    const linearRgb = [
      3.2404542 * x - 1.5371385 * y - 0.4985314 * z,
      -0.969266 * x + 1.8760108 * y + 0.041556 * z,
      0.0556434 * x - 0.2040259 * y + 1.0572252 * z,
    ];
    const channels = linearRgb.map((value) => {
      const srgb = value <= 0.0031308
        ? value * 12.92
        : 1.055 * value ** (1 / 2.4) - 0.055;
      return Math.round(Math.max(0, Math.min(1, srgb)) * 255);
    });

    return `rgb(${channels.join(" ")})`;
  }

  function neutralArtworkPalette(lightness) {
    const tone = Math.max(0, Math.min(1, lightness / 100));
    return [
      `hsl(208 34% ${Math.round(34 + tone * 22)}%)`,
      `hsl(32 42% ${Math.round(38 + tone * 24)}%)`,
    ];
  }

export function updatePlayIcon() {
  const playing = !dom.audio.paused && !dom.audio.ended;

  dom.playIcon.textContent = playing ? "pause" : "play_arrow";

  dom.playButton.setAttribute("aria-label", playing ? "Pause" : "Play");
}

export function updateNavigationButtons() {
  const hasTrack = state.currentTrackIndex >= 0;

  dom.previousButton.disabled = !hasTrack;
  dom.nextButton.disabled = !hasTrack;
}

export function updatePlayingRows() {
  dom.trackList.querySelectorAll(".track-row").forEach((row) => {
    row.classList.toggle(
      "is-playing",
      row.dataset.trackId === String(state.currentTrackId),
    );
  });
}

export function updateTimeUI() {
  const duration = Number.isFinite(dom.audio.duration) ? dom.audio.duration : 0;

  const position = Number.isFinite(dom.audio.currentTime)
    ? dom.audio.currentTime
    : 0;

  const percentage = duration > 0 ? (position / duration) * 100 : 0;

  dom.seekBar.value = String(percentage);
  dom.seekBar.style.setProperty("--range-progress", `${percentage}%`);

  dom.mobileSeekBar.value = String(percentage);
  dom.mobileSeekBar.style.setProperty("--range-progress", `${percentage}%`);

  dom.currentTime.textContent = formatDuration(position);

  dom.totalTime.textContent = formatDuration(duration);
}

export function updateVolumeIcon() {
  const muted = dom.audio.muted || dom.audio.volume === 0;

  dom.volumeSlider.style.setProperty(
    "--range-progress",
    `${Number(dom.volumeSlider.value) * 100}%`,
  );
  dom.volumeIcon.textContent = muted ? "volume_off" : "volume_up";
}

export function updateShuffleRepeatUI() {
  dom.shuffleButton.classList.toggle("is-active", state.shuffle);

  dom.shuffleButton.setAttribute("aria-pressed", String(state.shuffle));

  dom.repeatButton.classList.toggle("is-active", state.repeatMode !== "off");

  dom.repeatButton.setAttribute("aria-label", `Repeat: ${state.repeatMode}`);

  dom.repeatOneDot.hidden = state.repeatMode !== "one";
}
