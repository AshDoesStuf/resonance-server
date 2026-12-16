import { state } from "../state.js";
import { dom } from "../dom.js";
import { apiFetch } from "../api/client.js";
import { getTrackArtist, getTrackTitle } from "../utils/format.js";

const TRACK_RESULT_LIMIT = 60;
const REQUEST_TIMEOUT_MS = 15000;
let showingAnalytics = false;
let selectedTrackId = null;
let selectedRequest = 0;
let statusRequest = 0;
let refreshTimer = null;

document.addEventListener("resonance:logout", resetAnalyticsView);

export function toggleAnalyticsView() {
  showingAnalytics = !showingAnalytics;
  dom.libraryContent.hidden = showingAnalytics;
  dom.analyticsContent.hidden = !showingAnalytics;
  dom.searchBox.hidden = showingAnalytics;
  dom.analyticsNavAction.querySelector("span:last-child").textContent =
    showingAnalytics ? "Your library" : "Audio analysis";
  dom.analyticsNavAction.querySelector("span.material-symbols-outlined").textContent =
    showingAnalytics ? "library_music" : "graphic_eq";
  dom.accountMenu.hidden = true;
  dom.accountMenuToggle.setAttribute("aria-expanded", "false");
  (showingAnalytics ? dom.analyticsTitle : dom.viewTitle).focus();

  if (showingAnalytics) {
    renderTrackChoices();
    refreshAnalytics();
    if (!selectedTrackId && state.allTracks.length) {
      selectTrack(state.allTracks[0].id);
    }
    refreshTimer = window.setInterval(() => {
      refreshAnalytics();
      if (selectedTrackId) loadTrackAnalysis(selectedTrackId, false);
    }, 20000);
  } else {
    window.clearInterval(refreshTimer);
    refreshTimer = null;
  }
}

function resetAnalyticsView() {
  window.clearInterval(refreshTimer);
  refreshTimer = null;
  showingAnalytics = false;
  selectedTrackId = null;
  dom.libraryContent.hidden = false;
  dom.analyticsContent.hidden = true;
  dom.searchBox.hidden = false;
  dom.accountMenu.hidden = true;
  dom.accountMenuToggle.setAttribute("aria-expanded", "false");
  dom.analyticsNavAction.querySelector("span:last-child").textContent = "Audio analysis";
  dom.analyticsNavAction.querySelector("span.material-symbols-outlined").textContent = "graphic_eq";
}

export async function refreshAnalytics() {
  if (!showingAnalytics) return;
  const request = ++statusRequest;
  dom.analysisRefreshButton.disabled = true;
  dom.analysisQueueMessage.textContent = "Refreshing queue status…";

  try {
    const response = await apiFetch("/api/v1/library/analysis/status", {
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
    if (!response.ok) throw new Error(`Queue status request failed (${response.status}).`);
    const status = await response.json();
    if (request !== statusRequest) return;
    renderQueueStatus(status);
  } catch (error) {
    if (request === statusRequest) {
      dom.analysisQueueMessage.textContent = error.message || "Could not load queue status.";
      dom.analysisQueueMessage.classList.add("is-error");
    }
  } finally {
    if (request === statusRequest) dom.analysisRefreshButton.disabled = false;
  }
}

export function renderTrackChoices() {
  const query = dom.analysisSearchInput.value.trim().toLocaleLowerCase();
  const tracks = state.allTracks.filter((track) =>
    `${getTrackTitle(track)} ${getTrackArtist(track)}`.toLocaleLowerCase().includes(query),
  );
  const shown = tracks.slice(0, TRACK_RESULT_LIMIT);
  dom.analysisTrackCount.textContent = query
    ? `${tracks.length.toLocaleString()} matches`
    : `${tracks.length.toLocaleString()} tracks`;

  if (!shown.length) {
    dom.analysisTrackList.innerHTML = '<p class="analysis-list-empty">No tracks match that search.</p>';
    return;
  }

  dom.analysisTrackList.innerHTML = shown.map((track) => `
    <button class="analysis-track-option ${String(track.id) === String(selectedTrackId) ? "is-selected" : ""}"
      type="button" data-track-id="${escapeAttribute(track.id)}"
      aria-pressed="${String(track.id) === String(selectedTrackId)}">
      <span class="analysis-track-option-copy">
        <strong>${escapeHtml(getTrackTitle(track))}</strong>
        <span>${escapeHtml(getTrackArtist(track))}</span>
      </span>
      <span class="material-symbols-outlined" aria-hidden="true">chevron_right</span>
    </button>
  `).join("");

  if (!query && tracks.length > TRACK_RESULT_LIMIT) {
    dom.analysisTrackList.insertAdjacentHTML("beforeend",
      `<p class="analysis-list-hint">Search to find another track. Showing ${TRACK_RESULT_LIMIT} of ${tracks.length.toLocaleString()}.</p>`);
  }
}

export function selectTrack(trackId) {
  selectedTrackId = trackId;
  renderTrackChoices();
  loadTrackAnalysis(trackId, true);
}

async function loadTrackAnalysis(trackId, showLoading) {
  const track = state.allTracks.find((item) => String(item.id) === String(trackId));
  if (!track) return;

  const request = ++selectedRequest;
  if (showLoading) {
    dom.analysisDetailEmpty.hidden = true;
    dom.analysisDetailContent.hidden = false;
    dom.analysisTrackTitle.textContent = getTrackTitle(track);
    dom.analysisTrackArtist.textContent = getTrackArtist(track);
    dom.analysisDetailStatus.textContent = "LOADING ANALYSIS";
    dom.analysisTrackMessage.textContent = "Checking saved analysis…";
    dom.analysisVersion.textContent = "";
    dom.analysisFeatureGrid.replaceChildren();
    dom.analysisWaveform.replaceChildren();
    dom.analysisBandChart.replaceChildren();
  }

  try {
    const response = await apiFetch(`/api/v1/library/tracks/${encodeURIComponent(trackId)}/analysis`, {
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok && response.status !== 202) {
      throw new Error(data.message || `Analysis request failed (${response.status}).`);
    }
    if (request !== selectedRequest) return;
    renderTrackAnalysis(data);
  } catch (error) {
    if (request === selectedRequest) {
      dom.analysisDetailStatus.textContent = "UNAVAILABLE";
      dom.analysisTrackMessage.textContent = error.message || "Could not load this analysis.";
      dom.analysisTrackMessage.classList.add("is-error");
    }
  }
}

function renderQueueStatus(status) {
  const values = {
    total: status.total ?? 0,
    pending: status.pending ?? 0,
    processing: status.processing ?? 0,
    completed: status.completed ?? 0,
    failed: status.failed ?? 0,
  };
  dom.analysisTotal.textContent = values.total.toLocaleString();
  dom.analysisPending.textContent = values.pending.toLocaleString();
  dom.analysisProcessing.textContent = values.processing.toLocaleString();
  dom.analysisCompleted.textContent = values.completed.toLocaleString();
  dom.analysisFailed.textContent = values.failed.toLocaleString();

  const percent = values.total ? Math.round(values.completed * 100 / values.total) : 0;
  dom.analysisProgress.setAttribute("aria-valuenow", String(percent));
  dom.analysisProgressFill.style.width = `${percent}%`;
  dom.analysisQueueMessage.classList.remove("is-error");
  dom.analysisQueueMessage.textContent = values.total === 0
    ? "No local audio files to analyze."
    : `${percent}% complete${values.processing ? ` · ${values.processing} processing` : ""}`;
}

function renderTrackAnalysis(data) {
  const status = data.status || "PENDING";
  dom.analysisDetailStatus.textContent = status.replaceAll("_", " ");
  dom.analysisDetailStatus.dataset.status = status.toLowerCase();
  dom.analysisVersion.textContent = data.analysisVersion ? `VERSION ${data.analysisVersion}` : "";
  dom.analysisTrackMessage.classList.remove("is-error");

  if (status !== "COMPLETED" || !data.result) {
    dom.analysisTrackMessage.textContent = status === "PROCESSING"
      ? "This file is being analyzed. Its results will appear here when ready."
      : status === "FAILED"
        ? data.failureMessage || "Analysis stopped after the retry limit."
        : "Waiting in the background queue. Results appear here when analysis completes.";
    return;
  }

  dom.analysisTrackMessage.textContent = `${formatDuration(data.result.durationMs)} · ${data.result.sampleRate.toLocaleString()} Hz · ${data.result.channels} source channel${data.result.channels === 1 ? "" : "s"}`;
  renderFeatures(data.result);
  renderWaveform(data.result.waveform?.peak || []);
  renderBands(data.result.frequencyBands || {});
}

function renderFeatures(result) {
  const features = result.spectralFeatures || {};
  const values = [
    ["RMS", formatNumber(result.rms, 4)],
    ["Peak", formatNumber(result.peak, 4)],
    ["Dominant", `${formatNumber(features.dominantFrequencyHz, 0)} Hz`],
    ["Centroid", `${formatNumber(features.centroidHz, 0)} Hz`],
    ["Bandwidth", `${formatNumber(features.bandwidthHz, 0)} Hz`],
    ["85% rolloff", `${formatNumber(features.rolloffHz, 0)} Hz`],
  ];
  dom.analysisFeatureGrid.innerHTML = values.map(([label, value]) => `
    <div class="analysis-feature">
      <span>${label}</span><strong>${value}</strong>
    </div>
  `).join("");
}

function renderWaveform(values) {
  if (!values.length) return;
  const points = downsample(values, 240);
  const peak = Math.max(...points, 0.001);
  const center = 56;
  const amplitude = 46;
  const upper = points.map((value, index) => {
    const x = index * 720 / Math.max(1, points.length - 1);
    return `${x.toFixed(1)},${(center - value / peak * amplitude).toFixed(1)}`;
  });
  const lower = [...points].reverse().map((value, index) => {
    const x = 720 - index * 720 / Math.max(1, points.length - 1);
    return `${x.toFixed(1)},${(center + value / peak * amplitude).toFixed(1)}`;
  });
  dom.analysisWaveform.innerHTML = `
    <line x1="0" y1="56" x2="720" y2="56" class="waveform-midline" />
    <polygon points="${[...upper, ...lower].join(" ")}" class="waveform-shape" />
  `;
}

function renderBands(bands) {
  const entries = Object.entries(bands);
  const max = Math.max(...entries.map(([, value]) => Number(value) || 0), 0.000001);
  dom.analysisBandChart.innerHTML = entries.map(([name, value]) => `
    <div class="analysis-band-row">
      <span>${escapeHtml(formatBandName(name))}</span>
      <span class="analysis-band-meter"><i style="width:${Math.max(0, Math.min(100, Number(value) / max * 100))}%"></i></span>
      <strong>${formatNumber(value, 5)}</strong>
    </div>
  `).join("");
}

function formatDuration(milliseconds) {
  const seconds = Math.max(0, Math.floor(Number(milliseconds) / 1000));
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;
}

function formatNumber(value, digits) {
  const number = Number(value);
  return Number.isFinite(number) ? number.toLocaleString(undefined, { maximumFractionDigits: digits }) : "—";
}

function formatBandName(name) {
  return name.replace(/([A-Z])/g, " $1").replace(/^./, (letter) => letter.toUpperCase());
}

function downsample(values, limit) {
  if (values.length <= limit) return values;
  return Array.from({ length: limit }, (_, index) => {
    const start = Math.floor(index * values.length / limit);
    const end = Math.max(start + 1, Math.floor((index + 1) * values.length / limit));
    let max = 0;
    for (let i = start; i < end; i++) max = Math.max(max, Number(values[i]) || 0);
    return max;
  });
}

function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (character) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[character]);
}

function escapeAttribute(value) {
  return escapeHtml(value);
}