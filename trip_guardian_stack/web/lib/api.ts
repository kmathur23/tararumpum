import {
  FeedbackResponse,
  GuardianEvent,
  LegEssentials,
  RedeemResponse,
  ReplanResponse,
  TokenBalance,
  TripCreateRequest,
  TripCreateResponse,
  TripReadResponse,
} from "./types";

const API_BASE = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8000/api/v1";

export class ApiError extends Error {
  status: number;
  detail: unknown;

  constructor(message: string, status: number, detail: unknown) {
    super(message);
    this.status = status;
    this.detail = detail;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: {
      "Content-Type": "application/json",
      ...(init?.headers ?? {}),
    },
    cache: "no-store",
  });

  if (!res.ok) {
    let detail: unknown = null;
    try {
      detail = await res.json();
    } catch {
      detail = await res.text();
    }
    const message =
      typeof detail === "object" && detail && "detail" in detail
        ? JSON.stringify((detail as { detail: unknown }).detail)
        : typeof detail === "string" && detail
          ? detail
          : `API error (${res.status})`;
    throw new ApiError(message, res.status, detail);
  }

  return res.json() as Promise<T>;
}

export function createTrip(payload: TripCreateRequest) {
  return request<TripCreateResponse>("/trips", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function getTrip(tripId: string) {
  return request<TripReadResponse>(`/trips/${tripId}`);
}

export function getEssentials(tripId: string) {
  return request<LegEssentials[]>(`/trips/${tripId}/essentials`);
}

export function replanTrip(
  tripId: string,
  delayMinutes: number,
  reason: string,
  extra?: {
    eta_drift_minutes?: number;
    weather_risk_level?: string;
    closed_poi_ids?: string[];
  }
) {
  return request<ReplanResponse>(`/trips/${tripId}/guardian/replan`, {
    method: "POST",
    body: JSON.stringify({ delay_minutes: delayMinutes, reason, ...(extra ?? {}) }),
  });
}

export function monitorTrip(tripId: string) {
  return request<GuardianEvent>(`/trips/${tripId}/guardian/monitor`);
}

export function submitFeedback(payload: {
  trip_id: string;
  user_id: string;
  rating: number;
  answers: Record<string, string>;
  comments: string;
}) {
  return request<FeedbackResponse>("/feedback", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function getTokenBalance(userId: string) {
  return request<TokenBalance>(`/tokens/${userId}`);
}

export function redeemPremium(userId: string) {
  return request<RedeemResponse>("/tokens/redeem", {
    method: "POST",
    body: JSON.stringify({ user_id: userId }),
  });
}

export function exportUrl(tripId: string, format: "json" | "pdf") {
  return `${API_BASE}/trips/${tripId}/export/${format}`;
}
