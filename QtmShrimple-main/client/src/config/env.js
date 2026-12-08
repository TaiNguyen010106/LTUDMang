const developmentServerUrl = "http://localhost:5001";
const runtime = globalThis.__SHRIMPLE_CONFIG__ || {};

const trimTrailingSlash = (value) => value.replace(/\/+$/, "");

export const API_URL = trimTrailingSlash(
    runtime.apiUrl || import.meta.env.VITE_API_URL
    || (import.meta.env.MODE === "development" ? developmentServerUrl : "/")
);

export const SOCKET_URL = trimTrailingSlash(
    runtime.socketUrl || import.meta.env.VITE_SOCKET_URL
    || (import.meta.env.MODE === "development" ? developmentServerUrl : globalThis.location.origin)
);

export const ASSET_BASE_URL = trimTrailingSlash(
    runtime.assetUrl || import.meta.env.VITE_ASSET_BASE_URL
    || (import.meta.env.MODE === "development" ? developmentServerUrl : globalThis.location.origin)
);

export const GOOGLE_CLIENT_ID = runtime.googleClientId || import.meta.env.VITE_GOOGLE_CLIENT_ID || "";
