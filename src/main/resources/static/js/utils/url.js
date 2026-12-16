import { state } from "../state.js";

export function normalizeBaseUrl(value) {
  return String(value || "")
    .trim()
    .replace(/\/+$/, "");
}

export function buildStreamUrl(streamData) {
  const rawUrl = streamData?.url || streamData?.streamUrl;

  if (!rawUrl) {
    throw new Error("The server did not return a stream URL.");
  }

  let url;

  try {
    url = new URL(rawUrl, `${state.baseUrl}/`);
  } catch {
    throw new Error("The server returned an invalid stream URL.");
  }

  if (streamData.token) {
    url.searchParams.set("token", streamData.token);
  }

  return url.toString();
}
